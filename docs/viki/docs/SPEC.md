# 背单词 App 二次开发规范 v0.1

> 基线：ankidroid/Anki-Android（GPL-3.0，后端部分 AGPL-3.0，API LGPL-3.0）
> 定位：家庭自用（暂缓对外分发），覆盖小学一年级至初三。学习数据**不直连任何云端**，以会话聚合经显式广播交给同一台设备上的屏幕守护 App（`com.family.screenlock`），由其累加、云同步并在家长面板「报表 → 背单词」呈现（时长 / 词量 / 正确率）。
> 本文是需求口径的单一事实来源。代码实现与本文不一致时，以本文为准并回改本文。
> 词卡来源、错题本与练习题型的细化口径见 `docs/FEATURE_SPEC_词卡与错题本.md`（2026-11-29）。

---

## 0. 术语与约定

| 术语 | 定义 |
|---|---|
| note | Anki 的一条笔记（一个单词的一条记录），本文用 `note_id` 标识 |
| card | note 的卡片实例，本文不作业务主语 |
| attempt | 一次作答提交 |
| 首答 (first attempt) | 该 note 在某学习会话中第一次提交的答案；决定正确率与调度 |
| 会话 (session) | 从进入学习页到退出（含屏幕熄灭、App 被杀）的一段时间 |
| 有效时长 | 经空闲剔除、封顶后的可计入学分的学习时长 |
| 小测 (quiz) | 独立的考核型会话，抽已学词，全拼写/听写，不可提示跳过 |
| 教材词包 | 按教材分册、精确到单元的词库 |
| 达标边界 | 参与考核判定的词汇范围（本文取北京中考纲要词表） |

版本号：本文用 `v0.x`，事件 `schema_version` 独立编（`1.0` 起）。

---

## 1. 范围与边界

### 1.1 做

1. 保留 Anki 内核能力：collection、FSRS 调度、apkg 导入、TTS、撤销、统计原始数据。
2. 重做学习端 UI/UX，向国内主流背单词 App（百词斩 / 万词王 / 傻瓜英语）看齐。
3. 学习行为全量事件化：**逐题明细只落本地**（审计/导出用），**会话级聚合经广播外发**给屏幕守护 App，由其计算时长、词量、正确率并进家长面板。
4. 内置三层词库：教材分册 + 课标等级 + 中考纲要。

### 1.2 不做（v0.x 明确排除）

- 账号体系、多档案切换（每个孩子一台设备，一台设备对应一个学生）。
- 社交、排行榜客户端展示（名次由家长面板侧呈现，本 App 不展示）。
- 云端 collection 同步（暂用 AnkiWeb 原生同步关闭状态，本地库为准）。
- 商业化分发、应用商店上架（家庭自用阶段不触发 GPL 分发义务，见 1.3）。

### 1.3 许可与改名（硬约束）

| 事项 | 要求 |
|---|---|
| 源码 | 保留 GPL-3.0 全文与原始版权声明；改动文件标"已修改" |
| 后端 | 后端部分 AGPL-3.0：若将来修改并部署为网络服务，需向使用者提供源码 |
| 商标 | 不得使用 "Anki" / "AnkiDroid" 名称、图标、包名 `com.ichi2.anki` |
| 分发 | 一旦发给家庭以外的人，必须公开完整对应源码（含构建脚本） |

约定：应用名 **Viki Words**，包名 `com.robb.vikiwords`（M0 前可改，首个对外版本后不可再动），图标自制，关于页保留开源致谢与许可证链接。

---

## 2. 目标设备与环境

| 设备 | 系统 | 用途 | 结论 |
|---|---|---|---|
| 小米 14 Ultra | 澎湃 OS（Android 14/15 一档） | M0 起全部阶段的主测试机 | 手机竖屏优先，横屏兼容 |
| 小米平板 5 Pro | 澎湃 OS 1（Android 13/14 一档） | 孩子实际使用设备 | 横屏两栏布局，M3 交付 |

共同要求：

- minSdk 沿用基线（不低于 23），targetSdk 跟基线最新。
- 侧载安装，签名用固定 keystore（`release.jks` + `keystore.properties`，不进公开仓库），否则无法覆盖升级、学习库会丢。
- 澎湃 OS 后台限制：**不做后台定时任务**，改为「会话结束立即广播 + 启动补发兜底」。广播是本机进程间通信，不额外唤醒网络，不申请 INTERNET 权限。
- 系统时间：本地时钟为准，仅写日志不做校正。`dayKey` 双方都按 04:00 学习日自算（守护 App 用 SafeClock 按同一 cutoff 口径算，不采信发送方时区；详见 §9.3「学习日口径」）。

---

## 3. 词库设计

### 3.1 三层结构

| 层 | 数据源 | 规模 | 作用 | 标签 |
|---|---|---|---|---|
| L1 教材分册 | 小学：北京版（北京出版社）1–6 年级；初中：**北师大版（北京师范大学出版社）新教材**，2024 版课标教材体系 | 按册/单元 | 学习顺序、生成 apkg | `BJ-1A`…`BJ-6B`、`BS-7A`…`BS-9B` |
| L2 课标等级 | 《义务教育英语课程标准（2022 年版）》附录 3 词汇表 | 二级 505 / 三级 ≈1600 / 三级+ ≈1800 | 年级达标率 | `L2-2`、`L3`、`L3+` |
| L3 中考纲要 | 北京市中考英语考试说明词表（课标 1600 + 补充 97，约 1700） | ≈1700 | **学分与考核判定边界** | `ZK` |

关键口径：

- **1–2 年级对应课标"预备级"，预备级以视听说为主、无词汇表**。因此 1–2 年级达标线只按教材单元走，不挂 L2 标签，不进 L3 统计。
- 课标词汇表**不标词性、不给中文释义**，释义由项目自建词条补；北京中考纲要词表带词性释义，可直接用。
- 教材词条与 L2/L3 做映射，产出 `tags`，用于"教材未教但纲要要考"的提前预警。

### 3.2 统一词条 schema

`docs/wordbank/schema.json`（L1 词包）：

```json
{
  "schema_version": "1.0",
  "book": {
    "code": "BJ-1A",
    "publisher": "北京版",
    "grade": 1,
    "term": 1,
    "level": "PRE",
    "year": 2024
  },
  "units": [
    {
      "unit": 1,
      "title": "Unit 1 Hello",
      "words": [
        {
          "id": "BJ-1A-u1-hello",
          "word": "hello",
          "ipa": "/həˈləʊ/",
          "pos": "int.",
          "cn": ["你好"],
          "example_en": "Hello, I'm Amy.",
          "example_cn": "你好，我是艾米。",
          "image": "img/hello.jpg",
          "audio_uk": "audio/hello_uk.mp3",
          "audio_us": "audio/hello_us.mp3",
          "syllable": "hel-lo",
          "tags": ["PRE"]
        }
      ]
    }
  ]
}
```

字段规则：

| 字段 | 必填 | 规则 |
|---|---|---|
| `id` | 是 | `<book>-u<unit>-<word小写去空格>`，全局唯一，**永不修改**（`note_id` 由它派生） |
| `word` | 是 | 原形小写；专有名词保留首字母大写 |
| `ipa` | 是 | 英式优先，美式差异写 `ipa_us` |
| `pos` | 是 | 词性缩写，多词性逗号分隔 |
| `cn` | 是 | 释义数组，首项为小学段主释义 |
| `example_en` | 是 | 自写或开放语料，**不得摘抄教材原句** |
| `image` | 否 | 缺图时走占位渐变卡，不阻断学习 |
| `tags` | 是 | 至少含 `书码` + `级别`，可多值 |

### 3.3 生成与校验

1. `wordbank/*.json` → 校验脚本（唯一性、拼写、ipa 非空、释义非空、图片/音频存在性）。
2. → 生成 apkg：一个教材版本一个牌组，一个单元一个子牌组；note type 见 §5.2。
3. → 生成 `manifest.json`：书码、单元数、词数、词条 id 范围、生成时间、内容哈希。
4. 词包进 App 的 `assets/`，首次启动按 manifest 差异增量导入，不覆盖已有学习进度。

### 3.4 版权红线

- 可用：单词、音标、词性、自写释义、自写例句、自制配图、TTS 生成音频。
- 禁用：教材原文例句、教材插图、出版社配套音频、教辅扫描件。
- 开源词表复用须逐个核许可证并留来源声明（Qwerty Learner 为 GPL-3.0，与本项目兼容）。

---

## 4. 学习流程与 UI

### 4.1 页面清单（v1）

| 页面 | 作用 | 关键交互 |
|---|---|---|
| 首页 | 今日任务卡片：新词 X / 复习 Y / 连续天数 | 单一大按钮"开始学习"，无牌组管理入口 |
| 选书页 | 教材版本 → 年级 → 单元 | 默认按当前年级自动定位，可改 |
| 学习页 | 单词卡 + 题型 + 三键 | 自动发音、进度条、右上角退出 |
| 结果页 | 本会话：新词/复习/正确率/用时 | 一张总结卡，无图表 |
| 小测页 | 抽词、计时、不可提示跳过 | 交卷即广播（`session_type=quiz`） |
| 家长区 | 长按/密码进入：同步状态（是否检测到守护 App）、词包更新、数据导出 | 孩子不可见 |

隐藏（不删代码，仅不入口）：浏览、牌组管理、卡片模板编辑、统计详情、高级设置。

### 4.2 note type（自定义，替代基线默认模板）

字段：`Word` `IPA` `POS` `CN` `ExampleEn` `ExampleCn` `Image` `AudioUK` `AudioUS` `Tags` `BookCode` `Unit`

卡片正面（模板级美观，M1 交付，不动 Kotlin）：

```
[图片区 40% 高]
 hello            /həˈləʊ/       int.
 🔊
[底部三键：不认识 / 模糊 / 认识]
```

卡片背面：释义 + 例句（中英分行）+ 音节拆分 + 发音按钮。

CSS 约定：主色单一强调色 + 大面积留白；字号阶梯 32/24/18/16sp；圆角 16dp；按钮最小触控区 48dp；不使用纯白底（用 #FAFAFA）与纯黑字（用 #1A1A1A）。

### 4.3 题型梯度

| 学段 | 可用题型 | 单题限时 |
|---|---|---|
| 1–2 年级 | 听音选图、听音选义（图形化，不依赖识字） | 45 s |
| 3–4 年级 | + 看词选义、字母拖拽拼词 | 45 s |
| 5–6 年级 | + 键盘拼写、例句填空 | 60 s |
| 7–9 年级 | + 听写、中译英拼写（小测主力） | 60 s |

日常学习流题型配比：选择题 : 拼写类 = 7 : 3。小测 **100% 拼写/听写/例句填空**。

### 4.4 交互硬规则

- 进入卡片后 300 ms 内自动播发音，可关。
- 作答后 800 ms 内给出正误反馈（颜色 + 图标 + 短振动），无弹窗。
- 错误时展示正确答案 + 发音，停留至少 2 s 才允许下一题。
- 一次会话默认 20 词（可配），达上限出结果页。
- 退出学习页需二次确认，确认文案含"本次已学 N 词"。

---

## 5. 判定规则

规则编号供代码注释与测试用例引用。

### 5.1 attempt 与计分

| 编号 | 规则 |
|---|---|
| R-01 | 提交一次答案 = 1 个 attempt |
| R-02 | 只有首答计入正确率；同卡重试记 `retry=true`，只进错词本，不进正确率 |
| R-03 | 同一 `note_id` 每日最多计 1 次首答（跨会话也只计第一次） |
| R-04 | 新词数 = 当日首次出现的 unique note 数；复习数单列，两者不合并 |
| R-05 | 当前未提交的题，退出时作废，不产生 attempt |

### 5.2 判对条件

| 题型 | 判对 | 容错 |
|---|---|---|
| 四选一 / 听音选义 / 听音选图 | 选中正确项 | 无 |
| 拼写 / 听写 | 与标准答案完全一致 | 忽略大小写、忽略首尾空格；**不做编辑距离容错**（`recieve` 判错） |
| 例句填空 | 同上 | 同上 |

### 5.3 特殊情形

| 编号 | 情形 | 处理 |
|---|---|---|
| R-10 | 点"提示"后答对（看释义/听发音/提示首字母） | `hinted=true`，**不计入首答正确率**，仍计入答题总数；调度 → Hard |
| R-11 | 点"我不认识" | 判错 + `known_gap=true`，进错词本；调度 → Again |
| R-12 | 超时未作答 | 判错 + `timeout=true`；1–2 年级阈值放宽 1.5 倍 |
| R-13 | 响应 < 800 ms 且答对 | 计入，但标 `suspicious_speed=true`，不进"快速掌握"奖励 |
| R-14 | 屏幕熄灭 / App 被杀 | 会话结束，`exit_reason` 记实，最后未提交题作废 |
| R-15 | 断网作答 | 正常判定并本地落库，`offline=true`，补传后以 client ts 排序 |

### 5.4 调度映射

| 结果 | rating |
|---|---|
| 答对 + 无提示 + 拼写/听写类 + 响应 < 8 s | Easy |
| 答对 + 无提示 | Good |
| 答对 + 有提示，或超时前勉强答对 | Hard |
| 答错 / 不认识 / 超时 | Again |

---

## 6. 考核与评分口径

### 6.1 三个基础指标

| 指标 | 定义 | 剔除规则 |
|---|---|---|
| 有效学习时长 | 学习页前台可见期间，相邻两次作答间隔计入，单间隔上限 120 s | 单会话答题数 < 3 不计；平均响应 < 1.5 s 判为乱点不计；单日封顶 30 min |
| 单词量 | 当日 unique 新词数 + 当日 unique 复习词数；广播只带会话内计数，日累计由守护 App 做 | 同词重复不计 |
| 正确率 | 本地分开统计 `accuracy_spell`（拼写/听写/填空首答）与 `accuracy_mc`（选择题首答）；广播只带合计 `correct_count / first_answer_count` | 提示后答对、超时、不认识均计入错误 |

### 6.2 综合分（周结算，满分 100）

| 项 | 权重 | 计算 |
|---|---|---|
| 有效学习时长 | 20 | `min(周有效时长, 180 min) / 180 min × 20`（6 天 × 30 min） |
| 新词学习量 | 20 | `min(周新词, 目标) / 目标 × 20`，目标按年级配置 |
| 拼写/听写首答正确率 | 30 | `accuracy_spell × 30` |
| 选择题首答正确率 | 10 | `accuracy_mc × 10` |
| 小测正确率 | 20 | 周小测 `accuracy × 20`；缺考记 0，当周可补测一次取高分 |

- 权重与封顶值写进本地配置（家长区可改），不再有服务端下发；改动发版或家长区手调。
- 综合分由家长面板/守护 App 侧结算，本 App 只提供口径与原始计数。
- 学分换算规则由接收方定义，不在本规范范围。

---

## 7. 事件模型

> 字段与枚举的逐条说明以 `docs/schema/events.schema.json` 的 `title` / `description` 为准（JSON 不支持注释，注释落在 schema 元数据里，IDE 与校验器都能读）。改字段必须同时改 schema 与本节。

四类事件。**只有 `session` 会外发**（广播 payload，字段见 §9.3）；`answer` / `quiz` / `device` 仅落本地 SQLite，供家长区导出与自查，不出端。

`session` 外发时不带信封字段（`event_id`/`schema_version`/`student_id`/`device_id`/`ts`/`client_seq`），这些只用于本地去重与排序。

新增必发字段 `first_answer_count`（首答总数）：守护 App 用它做正确率分母，`correct_count / first_answer_count` 才是准确正确率。

### 7.1 公共字段（每条事件都带）

| 字段 | 类型 | 说明 |
|---|---|---|
| `event_id` | string | UUIDv4 |
| `schema_version` | string | 固定 `"1.0"` |
| `type` | string | `session` / `answer` / `quiz` / `device` |
| `student_id` | string | 平台下发 |
| `device_id` | string | 设备首次启动生成，见 §8 |
| `ts` | string | ISO8601 UTC，客户端时间（仅排序参考） |
| `client_seq` | int | 设备内单调递增，用于断网补传排序 |

### 7.2 session

```json
{
  "type": "session",
  "session_id": "s-...",
  "session_type": "study",
  "book": "BJ-1A",
  "unit": 1,
  "started_at": "2026-11-27T12:05:00Z",
  "ended_at": "2026-11-27T12:32:10Z",
  "duration_ms": 1520000,
  "idle_ms": 110000,
  "new_count": 8,
  "review_count": 12,
  "answer_count": 26,
  "first_answer_count": 21,
  "correct_count": 19,
  "exit_reason": "normal",
  "offline": false
}
```

`exit_reason` 枚举：`normal` `app_kill` `screen_off` `back` `crash`。

### 7.3 answer

```json
{
  "type": "answer",
  "session_id": "s-...",
  "note_id": "BJ-1A-u1-hello",
  "card_id": "c-...",
  "word": "hello",
  "book": "BJ-1A",
  "grade": 1,
  "unit": 1,
  "question_type": "listen_choose_meaning",
  "attempt_index": 1,
  "is_first": true,
  "hinted": false,
  "hint_types": [],
  "response_ms": 4200,
  "correct": true,
  "timeout": false,
  "skipped": false,
  "suspicious_speed": false,
  "rating_mapped": "good",
  "scheduled_days": 3,
  "offline": false
}
```

`question_type` 枚举：`word_choose_meaning` `meaning_choose_word` `listen_choose_image` `listen_choose_meaning` `spell_keyboard` `spell_drag` `dictation` `cloze`。

### 7.4 quiz

```json
{
  "type": "quiz",
  "quiz_id": "q-...",
  "paper_id": "p-2026W48-01",
  "started_at": "...",
  "finished_at": "...",
  "item_count": 18,
  "correct_count": 15,
  "accuracy": 0.833,
  "duration_ms": 640000,
  "abnormal": { "screen_off": 0, "app_switch": 1, "rooted": false },
  "items": [ { "...": "answer 结构，去掉 session 相关字段" } ]
  }
```

### 7.5 device（心跳 / 状态）

```json
{
  "type": "device",
  "app_version": "1.0.0",
  "app_signature_hash": "sha256:...",
  "device_model": "Xiaomi 14 Ultra",
  "os_version": "Android 15 / HyperOS 2",
  "clock_offset_ms": 8200,
  "queue_backlog": 3,
  "cold_start_at": "..."
}
```

### 7.6 不采集

真实姓名、手机号、通讯录、位置、IMEI、剪贴板、应用列表。学生标识一律用平台下发 ID，昵称仅用于本机显示。

---

## 8. 身份与设备（全部本地）

**不再与任何自建服务端配对**，也不上报 `device_id` / `student_id`。数据出端只有一条路：广播给屏幕守护 App（见 §9）。

| 编号 | 规则 |
|---|---|
| D-01 | 首次启动生成 `device_id`（UUIDv4）存 DataStore，`allowBackup=false`，禁换机克隆带入；**只用于本地留痕与导出，不外发** |
| D-02 | 不做账号、不做配对码、不交换 HMAC 设备密钥。两个孩子的区分交给各自平板上的守护 App 实例天然完成（一台平板一份守护配置） |
| D-03 | 昵称、头像仅本机显示（学习页顶部常显），不参与任何上报 |
| D-04 | 换机/重装：旧机"家长区 → 导出数据包（JSON）"，新机可导入用于查看历史；守护 App 侧的历史不迁移，按新一天重新累计 |
| D-05 | App **不申请 INTERNET 权限**（这是广播方案带来的最大收益）：没有网络能力，就不存在后台偷传与未成年人模式下的联网限制问题 |

---

## 9. 上报通道：显式广播给屏幕守护 App

协议依据：`screen-lock-app/docs/word-report-api.md`（v2，守护 App v1.15.94+ / versionCode 191+）。

### 9.1 链路

```
Viki Words ──显式广播(REPORT_WORD)──> 守护 App WordReportReceiver
                                        │ session_id 去重 + 按天累加 → cfg.word_daily
                                        ▼
                                   CloudSync 心跳 state.wordStudy → Worker daily 表
                                        ▼
                                   家长面板「报表」页「背单词」卡
```

我方**不接触云端地址、设备密钥、鉴权令牌**；鉴权、离线队列、上报节奏全在守护 App 侧。

### 9.2 调用契约

| 项 | 值 |
|---|---|
| Action | `com.family.screenlock.REPORT_WORD` |
| 目标包 | `com.family.screenlock`（可设，但不是必须项） |
| 组件 | `com.family.screenlock/com.family.screenlock.WordReportReceiver`（`exported=true`、**无 intent-filter**）——**必须显式 `setComponent`，否则广播被静默丢弃** |
| 权限 | 我方 manifest 必须声明 `<uses-permission android:name="com.family.screenlock.permission.WORD_REPORT"/>`；守护端以 `signature` 级保护，同签名才拿得到 |
| 发送方式 | `Intent(action).setComponent(ComponentName("com.family.screenlock","com.family.screenlock.WordReportReceiver"))`，可选再 `.setPackage(...)`；**禁止隐式广播**（部分 ROM 拦） |
| 安装顺序 | **先装守护端**（它定义该权限），再装 Viki Words；反过来装，权限申请时权限还不存在，会被永久拒绝 |
| Extras | `payload`(String, 必填，session JSON 原文)、`sig`(String, HMAC 模式必填，小写 hex 64 字符) |
| 时机 | 每次会话结束发一条：正常结束、返回、熄屏、被杀、崩溃补发；`quiz` 会话同样要发 |
| 大小 | < 2 KB（只发聚合，不发逐题） |

一条会话只发一次；重试用**同一个** `session_id`，守护端按 `session_id` 当天去重（最多保留 500 条，日切重置）。

### 9.3 payload 字段（我方必发 / 守护端消费）

| 字段 | 我方取值 | 必填 | 守护端用途 |
|---|---|---|---|
| `session_id` | `s-yyyyMMdd-HHmmss-<6位随机>`，全局唯一 | 是 | 当天去重键 |
| `session_type` | `study` / `quiz` / `plan` | 是 | `quiz` 单独留痕、`new_count` 强制 0；`plan` 只带今日目标、不带任何计数字段（见下「今日计划 plan 包」） |
| `duration_ms` | 有效时长（剔除 idle；单段间隔封顶 60 s；2026-12-01 起**不再按日封顶**） | 是 | 取整到秒后累加 |
| `new_count` | **已完成**的去重新词数（`quiz` 恒 0） | 是 | 新学词量（词级，不是作答次数） |
| `review_count` | **已完成**的去重复习词数 | 是 | 复习词量（词级） |
| `answer_count` | 总作答次数 | 是 | 仅留痕，必须 ≥ `correct_count` |
| `correct_count` | 完成的词里两题全对、没回炉过的**词**数 | 是 | 旧卡片正确率分子（词级，2026-12-12 起） |
| `first_answer_count` | **答过的去重词数**（含中途退出没做完的） | 否（强烈建议） | 旧卡片正确率分母 / 作答覆盖度 |
| `new_correct_words` | 完成的新词里两题全对、没回炉的词数（`quiz` 恒 0） | 否（**2026-12-12 新增**） | 新学正确率 = `new_correct_words / new_count` |
| `review_correct_words` | 完成的复习词里同上口径的词数 | 否（**2026-12-12 新增**） | 复习正确率 = `review_correct_words / review_count` |
| `book` / `unit` | 册码 / 课次号（原始值，如 `BJ-1A` / `3`） | 否 | 守护端课本分栏 key = `book + " U" + unit`；**跨册会话不发**，只进总账 |
| `goal_new` | 今日**新词目标**（首页「新词 x/7」的分母） | 否（**2026-12-13 新增**） | 目标进度分母；`0` = 今天明确不学新词，字段缺失 = 未上报（≠ 0） |
| `goal_review` | 今日**复习目标**（首页「复习 x/20」的分母，= `min(设置上限, 当日就绪复习数 + 今日已复习词数)`；盘子只算复习侧，新词已过不计入） | 否（**2026-12-13 新增**） | 同上 |
| `done_new` | **截至本场结束**、当日已学新词数（去重词，含本场，可超目标）；**2026-12-14 起直接取 `day_new`**，同一本账 | 否（**2026-12-13 新增**） | 直接画进度；旧版守护端做校验用，`2.26.0+` 恒等于 `day_new` |
| `done_review` | **截至本场结束**、当日已复习词数（去重词，含本场，`quiz` 复习也计入）；**2026-12-14 起直接取 `day_review`** | 否（**2026-12-13 新增**） | 同上 |
| `day_key` | **学习日起始日期** `yyyy-MM-dd`（04:00 cutoff，与内核 `dayCutoff` 同源；下面 `day_*` 都是这个学习日的账）。例 `2026-12-15` 表示 12-15 04:00 ～ 12-16 04:00，取起点日期不是结束日期 | 否（**2026-12-14 新增；2026-12-16 #81 由自然日改为学习日**） | 换天判据：`day_key` 变了就是新的学习日；双方按 key 直接记账展示，不用本地自然日重算 |
| `day_new` / `day_review` | 当天**全量**已完成新词 / 复习词（去重词，含本场） | 否 | 与 `done_new` / `done_review` 同值，保留旧字段做兼容与交叉校验 |
| `day_new_ok` / `day_review_ok` | 当天全量里「词级零失误」的词数（两题全对、没回炉） | 否 | 当天正确率 = `day_new_ok / day_new` + `day_review_ok / day_review` |
| `day_correct_count` | `day_new_ok + day_review_ok` | 否 | 直接画「今天答对多少个词」 |
| `day_answer_count` | 当天全部作答次数（含没做完就退出的） | 否 | 与 `day_new+day_review` 对比可看出「练了多少但没过几词」 |
| `day_duration_sec` | 当天有效学习秒数（`quiz` 不计，与首页「已学 X 分钟」同源） | 否 | 直接覆盖，别再自己累加 |
| `day_sessions` / `day_quiz_sessions` | 当天会话场次 / 其中小测场次 | 否 | 小测次数直接读 `day_quiz_sessions` |
| `day_quiz_answer_count` / `day_quiz_correct_count` | 当天小测累计答题数 / 答对数（= 各场之和） | 否 | 「今天练了几题、对几题」 |
| `day_quiz_items` | 当天**每场小测**明细：`[{"id","a","c","t","at"}]`（a=答题数，c=答对数） | 否 | 想按场展示就逐条读；想算总数就用上面两个汇总字段 |
| `day_books` | 当天按册的账：`{"BS-7B":{"new":{"n","ok"},"review":{"n","ok"}}}`，每本两侧都齐 | 否 | 家长端课本分栏直接覆盖，**不再依赖单场的 `book`**（跨册会话也能分栏） |
| `day_first_answer_count` / `day_first_correct_count` | 当天学习会话（`study`）里每个词**第一次作答**的总数与答对数；同词当天只计一次，不含小测/跟读，回炉重答不覆盖 | 否（**2026-12-21 新增**） | 家长端首答正确率分子/分母 |
| `day_first_accuracy` | `round(day_first_correct_count * 100 / day_first_answer_count)`，0–100 整数；分母为 0 时为 `null` | 否（**2026-12-21 新增**） | 直接展示「首答正确率」；与首页同口径，和 `day_answer_count` 口径的当日作答正确率不是同一个数 |
| `day_pron_total_count` | 当天跟读任务数（按「单词+题型+句子」去重后的最新状态总数，含完成/跳过/无声音） | 否（**2026-12-21 新增**） | 当天跟读任务总量 |
| `day_pron_done_count` | 当天已完成（DONE）的跟读任务数（同题再读只取最新，不重复计） | 否（**2026-12-21 新增**） | 跟读完成次数 |
| `day_pron_word_done_count` / `day_pron_sentence_done_count` | 已完成里单词跟读 / 例句跟读的数量 | 否（**2026-12-21 新增**） | 区分单词、例句跟读量 |
| `day_pron_avg_score` | 已完成跟读任务最新分数的算术平均，0–100 整数；无完成为 `null` | 否（**2026-12-21 新增**） | 跟读平均分 |
| `day_pron_skipped_count` / `day_pron_no_speech_count` | 当天最新状态为主动跳过 / 未检测到声音的任务数 | 否（**2026-12-21 新增**） | 跟读跳过、无声音次数（不计入完成与平均分） |
| `day_pron_perfect_count` / `day_pron_great_count` / `day_pron_good_count` / `day_pron_keep_going_count` / `day_pron_try_again_count` | 已完成跟读按最新等级分布的数量（五档：≥90 / 80–89 / 70–79 / 60–69 / <60） | 否（**2026-12-21 新增**） | 家长端展示跟读等级分布 |
| `day_pron_new_*` / `day_pron_review_*` / `day_pron_quiz_*` | 按入口拆分的跟读统计，每组 6 个字段：`done_count`、`word_done_count`、`sentence_done_count`、`avg_score`、`skipped_count`、`no_speech_count`；口径同汇总字段（按题取最新状态）。旧版本无来源的记录不进三类，只在汇总里 | 否（**2026-12-21 新增**） | 分别展示新词学词跟读、复习例句跟读、跟读小测 |
| `started_at` / `ended_at` | ISO8601 UTC | 否 | 仅审计留痕 |
| `exit_reason` | `normal`/`app_kill`/`screen_off`/`back`/`crash` | 否 | 仅写日志；**非 normal 照样计入** |
| `idle_ms` / `offline` / `suspicious` | 本地判定值 | 否 | 守护端忽略，但我们带上便于以后对齐 |

**词级零失误口径（2026-12-12，对齐守护端 v1.15.140 / 百词斩分栏）**：同一个词只记一笔结论——回炉补答再答对，结论不变，所以 `new_correct_words` / `review_correct_words` 不会被洗成满分。分母用去重词数，不用作答次数（新词有两道题，按作答次数算会把词量翻倍）。课本栏只在整场会话的词都归同一本、同一课时才发 `book` / `unit`；跨册会话不发，守护端拿不到 `book` 就只累总账、不建课本栏。

**「完成」口径（2026-12-13 修订）**：`new_count` / `review_count` / `*_correct_words` / `done_*` 一律只算**做完并结算**的词——一个词的全部题答完、走过 `VikiStudy.settle` 结算流程的那一刻才 +1（settle 对调度失败容错，返回 true 不代表卡片必然写库），与首页 revlog、牌组剩余数同一时刻。答到一半退出（例如只答了选择题就走）时该词仍是未学新卡，这些字段都是 0，而 `answer_count` / `first_answer_count` 仍如实记录作答。这样家长端、首页、学习页三处不会出现「孩子只答了一半，分数却 +1」的虚高。

**今日目标 / 完成量（2026-12-13 新增 4 字段）**：`goal_*` 是首页那两个分母的当天快照（由 `VikiGoal.vikiGoalPlan` 写一份，报告层只读不重算，保证孩子看到的数与家长端一致）；`done_*` 是**含本场的绝对值快照**（不是"本场新增量"），只统计已完成的词，同一学习日同一词只算一次，一个词当天先当新词学又当复习考只计进 `done_new`。因此重发同一 `session_id` 时 `done_*` 不变，守护端直接覆盖当天最新值即可，不需要自己做加减。`done_*` 允许超过 `goal_*`（多学不截断）；跨 04:00 切日边界后的首场 `done_*` 变小属正常换天。

**小测会话（2026-12-13 落地）**：小测页（「随手练一练」）进题即建 `session_type=quiz` 会话，做完看结果页按 `normal` 结账，退出/被销毁按 `back` 结账。`duration_ms` 恒 0（首页对这条入口明写「不计时长」，不污染每日时长与「已学 X 分钟」）；`new_count` / `new_correct_words` 恒 0；`answer_count` / `first_answer_count` / `correct_count` / `review_count` / `review_correct_words` 照常记，`done_review` 同步上升。口径：小测只结账**已学过（非新卡）**的词（`VikiStudy.settleByWord` 返回卡 type > 0），答到新卡不记账也不计新词。

**今日计划 plan 包（2026-12-15，#56）**：除 `study`/`quiz` 场次外，另发一条 `session_type="plan"` 的今日目标包，覆盖「今天没任务（`goal_new=0 && goal_review=0`）孩子不会开 App、一场会话都不产生」的空档。触发三时机：A1 进首页（onResume 先按快照/设置发一条，统计就绪后再按库存收窄值纠正）、A2 当日计划算完（`vikiGoalPlan`）、A3 设置页改目标后；同日同值幂等不重发，目标变了换新 `session_id`。payload 仅 `session_id`（`plan-yyyyMMdd-<4位随机>`）、`session_type="plan"`、`goal_new`、`goal_review`（均按当日库存收窄，0 也发）、`day_key`、`generated_at`；**不带** `new_count`/`review_count`/`answer_count`/`correct_count`/`duration_ms`/`day_*`/`done_*` 任何计数字段（带 `day_key+day_*` 会走当日全量覆盖通路，把统计整条替换掉）。plan 不落补发队列、不写当日账、不计健康度 streak；旧守护端回 `2/bad_payload` 或无接收方一律丢弃，不重试、不提示用户，也不许伪装成 `study`（会污染场次与正确率分母）。

**当日全量 `day_*`（2026-12-14 落地，配合守护端「覆盖更新」）**：客户端维护一本**按词学习日账**（`dayword_<dayKey>`，一个词一行 `{n,ok,b,u}`，`putIfAbsent` 保证同词同学习日一笔），每次上报都从这本账算出「本学习日到目前为止」的全量塞进 payload。所以同一 `day_key` 下的每条 payload 都是**完整快照**：重发、补发、乱序都不会翻倍，守护端拿到就直接覆盖，不必再自己累加。口径与 `done_*` 完全同源（一个词当天只进一侧、先新后复只计新词），两处数字天然一致，可互相校验。`day_answer_count` / `day_sessions` / `day_quiz_sessions` / `day_quiz_items` 是当天按场累计的小账；`day_duration_sec` 取当天 `daysec_<dayKey>`（`quiz` 恒不加时长）。账本保留 45 天，随 `pruneDayDone` 一起清。

**学习日口径与落账时机（2026-12-16，#81）**：
- **日界统一 04:00 学习日**：界面 revlog、内核调度、`VikiStats`、目标/达标账（`dayword_` / `goalmet_`）、星数账、上报 `day_*` / `daysec_` / 时长键 / `goal_snap_day` / `plan_day` 全部切到同一学习日（`VikiDay.learningDayKey`，起点 04:00，取起始日期）。凌晨 00:00–04:00 学的词归前一个学习日，与自然日日历最多差 4 小时边界。（旧 `viki_gdone_` 第二本账已于 2026-12-17 退役，完成数统一读 `dayword_` 词账。）
- **即时落账（防被杀丢账，优先级最高）**：`onWordSettled` 当场把已结算词 `putIfAbsent` 写进 `dayword_<dayKey>`，`onAnswer` 当场累加 `dayanswer_<dayKey>`，不等会话 `close()`。进程被杀 / 升级强杀 / 后台清理导致 `close()` 没跑时，本场进度已在账本里，不会从零开始。
- **重拉兜底补报**：冷启动 / 回前台 `flushQueue` 时，若账本有本学习日完成量 / 作答 / 时长、而补发队列里还没有任何当天记录，就按账本造一条全量快照（`session_id=replay-<dayKey>-<随机>`，`session_type=study`）补发；覆盖式合并，重复补不翻倍。
- **退出 / 回前台补报**：首页 `onResume` 除发 plan 外同时 `flushQueue`，把待发包与账本累计一并带上。
- **跨 04:00 计划重发**：plan 幂等键随 `dayKey` 变，切日后 `same=false` 自动重发新学习日计划；goal 快照跨日过期后回落设置值。
- 注：备份快照去重键（`VikiBackup`）不上报、不参与达标，仍按自然日，不在本次统一范围内。

**跨册同词口径（2026-12-16，#73，取向：词级认词）**：
- **背景**：同一词在导入的每册各有一张独立 note/卡（跨 noteId，非同一 note 多模板）；当前库 3626 词头、2035 个多卡词，全部跨册。
- **1. 已学状态按词聚合**：任一册卡 `type≠0`（lrn / rev / 重学）即算该词已学。小测池、错题本、主会话新词/复习判定、首页已学统计一律按词，不按单张卡。
- **2. 作答落主卡**：该词已有已学卡时，作答只作用于主卡（已学卡里优先计划册内，再取调度最成熟 / `ivl` 最大的一张）；不在未学副本卡上重复作答，也不把已学词当新词入学。该词全新（全 `type=0`）时，答计划册内那张新卡入学，其余副本保持新卡。
- **3. 记账按词**：`dayword` / `done_new` / `done_review` / `new_count` / `review_count` 一律 unique word（与现有 `day_*` 词级账同源）；一个词当天先新后复只计新词。R-04 的「unique note」表述后续按词级回改。
- **4. 错题本标签**：`viki_weak` 挂该词全部匹配 note（保证任一副本进会话都能识别为错题），但作答与毕业进度只走主卡。
- **5. 新词段去重**：词级已学词不再作为新词推给孩子，其未学副本不重复入学。
- **实现状态（B 治本，2026-12-17 落地第一轮）**：
  - 已落地：②作答落主卡——`nextBatchInWords` 候选按「已学+计划内 > 已学 > 计划内 > 其他」排序，同词取主卡、其余副本兜底；`settleByWord` 按 `type≠0` 优先 → `-ivl` 降序取主卡。③记账按词——新增 `WordReport.settledToday(ctx)` 读 `dayword` 账本返回词级 (新词, 复习)；`VikiStudy.settledNewToday/settledRevToday`、`remaining`、`nextBatch` 预算、`VikiStats.newToday/revToday`、`VikiGoalPlan.revDone` 全部改读账本，不再数 revlog `type=0` 行；2026-12-17 收口：复习侧读数（`revToday` / `revDone` / 复习预算 `learnedRev`）也由 gdone 第二本账切到词账复习侧，`viki_gdone_` 记账函数与写入点退役，UI 进度与上报 `day_*` 同源（#111）。⑤主会话新词段去重——`nextBatch` NEW 段经 `learnedWordHeads()`（任一册 `type≠0` 的词头集合）排除已学词的未学副本，不回段内兜底补位；指定词集 / 错题本路径不走此过滤。①小测池已词级聚合——`VikiQuizScreen.loadLearnedWords()` 按 `type≠0` 词头入集合、按词去重；主会话已学统计走账本词级（③）。
  - 待办：+4 疑点——小测已学 lrn 卡作答被内核记 `type=0`，层级已定位：两参 `Scheduler.answerCard(card, rating)`（libanki `Scheduler.kt:141`）states 取自 `backend.getSchedulingStates(card.id)`，落库 type 由预编译 native 后端判定（仓内无源码，黑盒）；小测卡不在标准队列，无法走三参双步。计数同源后展示层已不受 revlog type 影响，调度落库 type 问题留待后续。
  - 回归：造「已学卡 + 未学副本」并存库面，主会话 / 错题本 / 词本 / 小测四条路径复核；首轮装机首页新词计数已对齐账本（10/7，改前 16/7）；SQL 复刻 7 词主卡全落已学卡闭环；⑤主会话新词段排除副本待有 NEW 库存库面真机复核。

**复习范围口径（2026-12-17，#110 甲方案）**：
- 新词、复习的**计数与取词**都只在当前计划册（选中词书对应牌组分支）内，对齐 Anki 原始「按牌组分支复习」模型；不再跨全书统计别册到期复习。
- 就绪口径对齐内核 `getQueuedCards` 与上游 `Scheduler.revDue`：rev 卡 `type=2、queue=2、due>=0、due<=today`；lrn 卡 `type=1、queue in (1,3)（学习中 q=1 / 当天重学 q=3）、due<=nowSec`（#119：q=3 当天重学同样计入就绪复习）。埋没/暂停（queue<0）、终止（type=3）、负 due 异常残留、未到期卡一律不计入。
- **分段快照重建前先还原残留卡（#116 方向① / #118）**：旧分段 filtered deck 里未答的残留卡挂在旧筛牌组、`did=筛牌组、odid=原册、due=负、原始 due 挪 odue`；重建备料前先对旧 deck 调内核 `emptyFilteredDeck(oldDid)` 把这些卡还原回原册（did=odid、due 还原 odue），再 `addOrUpdateFilteredDeck` 重新装料。否则残留卡按原册 `deck:` 搜索匹配不到、计数按原册 + `due>=0` 也排除负 due，REVIEW 段取空兜底跳新词。
- **答错当天重考交内核 lapse 队列（#120 修法 B2）**：撤掉 Viki 手动 `setDueDate(…,"0")` 强制把卡拉回今天的第二套排期账（含 forceRetry 额外次数开关与本地 retryday/retrycnt 账本）；答错后由内核 `lapse` 按 `lapse.delays` 步长进入重学队列（q=3）。答对路径一律走标准 `sched.answerCard` 由内核算下次复习间隔，Viki 不手动改到期日。会话内补答（`vikiAnswerRetry`）与本项无关，保留。
- **今日已答 rev 卡不计剩余就绪（#115）**：revlog 已有今日作答流水（`type<>4` 手动改到期、`id>学习日起点 04:00`）的 rev 卡，调度器今日队列不再重复排，首页/分母/快照剩余一并排除，避免数到一张取不到的「幽灵就绪」导致 REVIEW 段取空兜底跳新词，也避免与已复习侧重复计入。lrn 卡短间隔后今日重考仍会排，不做今日已答排除。
- 首页「该复习 N / 逾期 N」、达标分母 `revTarget`、`remaining.revLeft/revCore/revCont` 与取词同范围同口径。目标池（CORE）段顺序：先复习目标词 → 再新词目标词，先把目标池清完；`coreCleared` 按**目标余量**（`remRev/remNew`）判定，库存空不把余量压成 0，避免目标没达成就被误判清空越级。目标池清完后才允许进继续池（CONT，硬上限加分练习，超额不计达标）；计划册内无就绪复习时 `revCore=0`，不再被全库虚高计数挡住空批次。
- 筛牌组复习段搜索 `is:due (deck:...)` 与新词段 `is:new (deck:...)` 同范围限定。
- 分段快照配方指纹 `sig` 含口径版本号 `DECK_SCHEME`：检索范围 / 就绪口径 / 筛牌组 search 模板变化时 bump 版本，旧快照指纹失配、强制重建，避免沿用旧口径空 deck（#110 复习段曾沿用甲方案前裸 `is:due` 空快照，新范围 search 未生效）。

**不外发**：`event_id`、`schema_version`、`student_id`、`device_id`、`ts`、`client_seq`，以及 `answer` / `quiz` / `device` 三类事件（守护端明确不消费逐题明细）。这些全部只落本地 SQLite，供家长导出与自查。

### 9.4 鉴权：两种模式，优先同签名

| 模式 | 条件 | 我方要做的 |
|---|---|---|
| **A 同签名（推荐，1.15.97 起为 manifest 权限）** | Viki Words 与守护 App 用**同一个签名证书** | 无需代码逻辑，只要两件事：① manifest 声明 `com.family.screenlock.permission.WORD_REPORT`；② 显式 `setComponent`（包名可给可不给，1.15.97 实测两种都接受） |
| B HMAC | 签名不同 | 家长在守护 App `cfg.word_report_hmac=true` 且设 `cfg.word_report_secret`；我方在设置页让家长填同一个 secret，对 **payload 原文** 做 HMAC-SHA256 取小写 hex 放 `sig`。签名串必须与 `putExtra` 传的字符串逐字节一致（键序/空格/转义任何差异都会失败） |

落地建议：直接让 Viki Words 用守护 App 相同的 release keystore 签名，走模式 A，省掉 secret 配置和"签名不一致"这类现场故障。

注意签名之外的两处**静默失败**（1.15.97 实测，都没有异常、没有日志）：

- 少 `setComponent`（只 `setPackage`+action）→ 广播无人接收，`resultCode` 仍是 0、extras 为空。
- 同签名但 manifest 少 `uses-permission` → 广播被权限挡在 `onReceive` 之外，同样 0 + 空 extras。

### 9.5 发送与重试策略（客户端）

| 触发 | 行为 |
|---|---|
| 会话结束 | 立即发**有序广播**并等回执（见 §9.8）；10 s 内无回执记 `unknown`，入队待补发 |
| App 启动/回前台 | 补发队列中状态非 `accepted/duplicate` 的 session（同一 `session_id`，守护端去重） |
| 队列上限 | 200 条 / 30 天，超限丢最旧并在本地记 `dropped_count` |
| 无守护 App | 设置页显示"未检测到屏幕守护"，数据继续本地留存，装上后自动补发 |

队列条目状态机：`pending → sending → accepted（终态）` / `duplicate（终态，已计过）` / `rejected（终态，需人工看原因）` / `unknown（可重试）`。**未拿到回执前一律不算已上报**，避免"以为发了其实被拒"

**跨天旧包判定（2026-12-14，按守护端 1.15.153 反馈收窄）**：补发时不能拿「本地今天」当阈值，否则会误杀唯一能救回的一场——23:50 断网学完入队、00:30 联网，此时守护端主快照还停在昨天，那一条它本来会正常合并并随心跳进云端。判据改为**回执里的 `day`**（守护端主快照已走到的那天）：`day_key < ack_day` 才丢（记 `rejected/stale_day`），其余一律照发一次。`ack_day` 取最近一次任意回执的 `day`，存 `last_ack_day`；未知（首装、清数据）时不丢，交给守护端判——它拒绝也回执 `1`，不会反复重试。另加时钟容错：`ack_day > 本地今天`（守护端时钟超前）时不启用丢弃，避免把自己的今日包误杀。

### 9.6 验收方法（真机）

1. 会话结束触发后查**落盘日志**（守护端用 `Slog`，只写文件不进 logcat）：
   `adb shell run-as com.family.screenlock grep WordReport files/logs/app-YYYY-MM-DD.log`
   应出现 `session <id> type=study ... -> day=...`。
2. 读守护 App 当日快照（需 root 或 debug 包 `run-as`）：
   `adb shell run-as com.family.screenlock cat shared_prefs/cfg.xml | grep word_daily`
   其中 `newCards / reviewed / correct / wrong / durationSec` 应等于当天所有 session 之和，且 `v=2`、`sessions`、`quizSessions` 存在。
3. 重发同一 session：`sessions` 不变，日志出现 `duplicate session ... ignored`。
4. 发 `session_type=quiz`：`newCards` 不变，`quizSessions` +1，`reviewed`/`durationSec` 增加。
5. 家长面板「报表」→「背单词」卡：新学/复习/正确率/用时/牌组/更新时间，心跳节拍内（≤1 min）可见。

### 9.7 通道核实结果（2026-11-28）

已确认可用，此前"未检出 Receiver"是我的核查方法错误（详见 `docs/DEVICES.md §6`）：

| 项 | 事实 |
|---|---|
| 包内组件 | `aapt dump xmltree` 证实 manifest 含 `WordReportReceiver`、`exported=true`；因无 intent-filter，`dumpsys package` 的 Resolver Table 不会列它 |
| 实机版本 | `1.15.94 / versionCode 191`，与文档一致 |
| 成功记录 | 落盘日志 `I/WordReport: session s-20261128-0001 type=study ... new=12 ... sec=1180`；`... type=quiz ... new=0 ... sec=1560` |

核查纪律（写进规范，避免重复踩）：**判断组件是否存在看 manifest（aapt/APK Analyzer），看是否接收成功看落盘日志，不看 logcat、不看 `result=0`**。

### 9.8 回执协议（需守护端配合实现，2026-11-28 已定要做）

目的：让发送方能区分"发出了"与"被接受"，调试不再靠翻守护端日志。

**发送端**：改用 `sendOrderedBroadcast`，自带结果接收器（无需在 manifest 声明 receiver，不新增可被外部调用的攻击面）：

```kotlin
val i = Intent("com.family.screenlock.REPORT_WORD")
    .setComponent(ComponentName("com.family.screenlock",
        "com.family.screenlock.WordReportReceiver"))   // 必须，缺了静默丢弃
    .putExtra("payload", payload)
ctx.sendOrderedBroadcast(i, null, object : BroadcastReceiver() {
    override fun onReceive(c: Context, intent: Intent) {
        val ex = getResultExtras(false)
        val hasDay = ex?.containsKey("day") == true
        when {
            resultCode == 0 && hasDay -> markAccepted(ex!!.getInt("today_duration_sec", 0))
            resultCode == 1 && hasDay -> markDuplicate()
            resultCode == 2 -> markRejected(resultData)
            else -> markUnknown()   // 0 但无 extras = 无接收方/无权限，不能当成功
        }
    }
}, null, Activity.RESULT_CANCELED, null, null)
```

**接受判定必须带 extras，不能只看 `resultCode`**：无人接收（缺 `ComponentName`）与无权限（少 `uses-permission`）两种情形，系统都把 `resultCode` 留在初始值 `0`、extras 为空（2026-11-28 实测）。

**接收端**（守护 App 在 `WordReportReceiver.onReceive` 内**同步** `setResult`，不得起异步任务后再 set）：

| resultCode | 含义 | `resultData` |
|---|---|---|
| `0` | 接受并已计入当日 | `null` |
| `1` | 当天已存在同一 `session_id`，去重丢弃（**按成功处理**） | `null` |
| `2` | 拒绝 | `unauthorized`（签名/HMAC 不匹配）/ `bad_payload` / `bad_session_id` / `disabled`（家长关闭接收） |

可选 extras：`session_id`、`day`（守护端算的 `yyyy-MM-dd`）、`today_duration_sec`（回填后我们的设置页可直接显示"今日已同步 X 分钟"）。

**类型约束（实测 1.15.95 踩到）：`today_duration_sec` 是 `Int`，不是 `Long`。读取必须 `getInt("today_duration_sec", 0)`；用 `getLong()` 不会报错，只会静默拿到默认值，表现为"回执里没有这个字段"。**

**实测结果（2026-11-28，14 Ultra，探针 `tools/ack-probe`）**

- 1.15.95 / 192（同签名靠包名校验）：`0` 正常、`1` 重复、`2` 三分支 `bad_session_id`/`bad_payload`/`unauthorized` 全部命中；去掉 `setPackage` 即 `unauthorized`。
- 1.15.97 / 194（改 signature 级 permission）：`0`/`1`/`2` 全部命中且日志改记 `via=signature`；**去掉 `setPackage` 仍 `accepted`**（包名不再参与判定）；只 `setPackage` 不给 `ComponentName` → `resultCode=0` 但 extras 为空、守护端零日志（静默丢弃）；同签名但不声明 `uses-permission` 的变体七条用例全为 0 + 空 extras、零日志。

回执延迟 60–140 ms，`quiz` 的 `new_count` 被置 0。

**兼容性**：回执是加分项，不是前提。守护端不实现回执时，发送方 10 s 超时 → `unknown` → 按 §9.5 重试（`session_id` 去重保证不翻倍）。

## 10. 客户端自检（不上报服务端，只用于本地标注与家长区提示）

原来的服务端风控清单作废——守护 App 只接收会话聚合，不接收逐题明细，也不做降权。以下判定改在客户端做，结果体现在 `suspicious` 标记与家长区提示，**不自动清零、不阻断学习**。

| 编号 | 本地判定 | 处置 |
|---|---|---|
| S-01 | 单日有效时长 > 30 min | 截断，不再累加 |
| S-02 | 单会话答题 < 3 条 或 平均响应 < 1.5 s | 该会话 `suspicious=true`（但仍照发，守护端忽略该字段） |
| S-03 | 单题响应 < 800 ms 且答对占比 > 30% | 同上标 `suspicious` |
| S-04 | 连续 8 题选同一位置 | 同上标 `suspicious` |
| S-05 | 系统时间与上次记录偏差 > 10 min | 以本地时钟自愈，仅写日志 |
| S-06 | 首答总数异常（`first_answer_count` > `answer_count`） | 修正为 `answer_count`，写日志 |
| S-07 | 小测期间切屏/熄屏 / root | 记入 `quiz.abnormal`（仅本地留存） |
| S-08 | 同 `note_id` 同日多次首答 | 只认 1 次，其余降为 `is_first=false` |
| S-09 | `session_id` 冲突（同日重复） | 重新生成一份，旧的按重试路径保留 |

原则：**标记 + 提示，不自动清零**。是否作废由家长判断。

---

## 11. 数据留存与隐私

- 接收方留存：由屏幕守护 App 与其云端决定（不在本规范范围）；我方不保存任何云端副本。
- 本机留存：事件队列 30 天；学习库随 App 数据。
- 本机导出：家长区可导出 `json` 全量事件，便于迁移或核对。
- 无第三方统计 SDK、无广告 SDK、不请求 `READ_PHONE_STATE`、`ACCESS_FINE_LOCATION`、`READ_CONTACTS`。

---

## 12. 里程碑与验收

| 阶段 | 交付 | 验收标准 |
|---|---|---|
| M0 | 编译可安装 APK，跑通一次复习 | 装到 14 Ultra，建一个牌组、导入一个 apkg、复习 10 词、切后台再回、横竖屏不崩 |
| M1 | 词库 + 模板级换脸 | 北京版一年级一个单元完整学完，界面接近主流 App 观感；词条校验脚本 0 error |
| M2 | 事件采集 + 广播打通守护 App | 学习 10 min 后，守护 App `cfg.word_daily` 与家长面板「背单词」卡可见时长/词量/正确率；重发同 `session_id` 不翻倍 |
| M3 | Reviewer 原生化（Compose）+ 多题型 + 平板横屏两栏 | 全流程无 Anki 原生痕迹；1–2 年级可独立完成一次会话 |
| M4 | 小测 + 风控 + 家长区 + 一周灰度 | 一周内无丢事件；风控标记能正确落到报表 |

---

## 13. 已定 / 待确认

已定（2026-11-27）：初中段教材 = 北师大版新教材（2024 版课标体系）；应用名 = Viki Words；包名 `com.robb.vikiwords`。
已定（2026-11-28）：**不再自建上报服务端**，数据经显式广播交给 `com.family.screenlock`（协议见 screen-lock-app/docs/word-report-api.md v2），App 不申请 INTERNET 权限。

| 编号 | 事项 | 状态 |
|---|---|---|
| Q-01 | 初中段教材版本（北师大版） | ✅ 已定 |
| Q-04 | 应用名（Viki Words） | ✅ 已定 |
| Q-02 | 守护 App 侧 build 需含 `.WordReportReceiver`（现有 1.15.94/191 未检出） | 待用户提供新构建（阻塞 M2 验收，不阻塞 M1） |
| Q-03 | 小测频率（周一次 or 双周一次） | 待定（改为本地配置，先按周一次实现） |

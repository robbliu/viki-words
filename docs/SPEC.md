# 背单词 App 二次开发规范 v0.1

> 基线：ankidroid/Anki-Android（GPL-3.0，后端部分 AGPL-3.0，API LGPL-3.0）
> 定位：家庭自用（暂缓对外分发），覆盖小学一年级至初三，学习数据实时上报，接入在线考核（时长 / 词量 / 小测正确率），参与评分排名并记入学分。
> 本文是需求口径的单一事实来源。代码实现与本文不一致时，以本文为准并回改本文。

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
3. 学习行为全量事件化并上报，供考核平台计算时长、词量、正确率、排名、学分。
4. 内置三层词库：教材分册 + 课标等级 + 中考纲要。

### 1.2 不做（v0.x 明确排除）

- 账号体系、多档案切换（每个孩子一台设备，一台设备对应一个学生）。
- 社交、排行榜客户端展示（排名由考核平台侧呈现）。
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
- 澎湃 OS 后台限制：**不做后台定时上报**，改为「会话结束立即上报 + 启动补传 + 可选前台服务兜底」。首次启动引导用户在系统设置里给"自启动 / 省电无限制"。
- 系统时间不可信：所有时间戳以服务端回传 `server_ts` 校正，客户端维护 `clock_offset_ms`。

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
| 小测页 | 抽词、计时、不可提示跳过 | 交卷即上报 |
| 家长区 | 长按/密码进入：上报状态、设备配对、词包更新、数据导出 | 孩子不可见 |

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
| 单词量 | 当日 unique 新词数 + 当日 unique 复习词数，两个数分开上报 | 同词重复不计 |
| 正确率 | `accuracy_spell`（拼写/听写/填空首答）、`accuracy_mc`（选择题首答）分开上报，不合并 | 提示后答对、超时、不认识均计入错误 |

### 6.2 综合分（周结算，满分 100）

| 项 | 权重 | 计算 |
|---|---|---|
| 有效学习时长 | 20 | `min(周有效时长, 180 min) / 180 min × 20`（6 天 × 30 min） |
| 新词学习量 | 20 | `min(周新词, 目标) / 目标 × 20`，目标按年级配置 |
| 拼写/听写首答正确率 | 30 | `accuracy_spell × 30` |
| 选择题首答正确率 | 10 | `accuracy_mc × 10` |
| 小测正确率 | 20 | 周小测 `accuracy × 20`；缺考记 0，当周可补测一次取高分 |

- 权重与封顶值全部由服务端 `GET /v1/config` 下发，改规则不发版。
- 排名由考核平台按综合分生成，App 端不展示名次。
- 学分换算规则由考核平台侧定义，不在本规范范围。

---

## 7. 事件模型

> 字段与枚举的逐条说明以 `docs/schema/events.schema.json` 的 `title` / `description` 为准（JSON 不支持注释，注释落在 schema 元数据里，IDE 与校验器都能读）。改字段必须同时改 schema 与本节。

四类事件，全部带 `event_id`（UUIDv4，客户端生成，服务端幂等）。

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

## 8. 设备配对（设备 ID 作为唯一键）

因为不做账号体系，`device_id` 承担学生身份，必须防自造、能迁移。

| 编号 | 规则 |
|---|---|
| D-01 | 首次启动生成 UUIDv4，存 DataStore，`allowBackup=false`，禁止换机克隆带入（防两台设备互撞） |
| D-02 | 配对方式：家长在考核平台后台创建设备 → 得 6 位配对码（有效期 10 min，一次性）→ 平板输入 → 服务端登记 `device_id → student_id` 并下发该设备 HMAC 密钥 |
| D-03 | 未配对设备可离线学习，但事件只落本地队列，不上报 |
| D-04 | 换机/重装：旧机"家长区 → 导出迁移码"，新机导入，服务端把旧 `device_id` 的历史挂到新 ID，旧 ID 标记 `retired` |
| D-05 | 设备指纹（型号 + 系统 + build 指纹 + 签名哈希）随事件上报；指纹突变下发告警，不自动断号（可能是系统升级） |
| D-06 | 学习页顶部常显昵称 + 头像，用于两个孩子互换平板时的人眼识别 |

---

## 9. 接口契约

Base：`{BASE_URL}/v1`。全部 HTTPS，JSON，UTF-8。

### 9.1 签名

- 每设备一个 HMAC 密钥，配对时下发，存 Keystore。
- header：`X-Device-Id`、`X-Ts`、`X-Nonce`（UUIDv4）、`X-Signature`。
- `X-Signature = HMAC-SHA256(key, X-Device-Id + "\n" + X-Ts + "\n" + X-Nonce + "\n" + sha256(body))`。
- 服务端校验：`|now - X-Ts| ≤ 300 s`；`nonce` 5 min 内不可重复。

### 9.2 `POST /v1/events`

- 批量，单次 1–50 条，`Content-Type: application/json`。
- 请求：`{ "batch": [事件...] }`
- 响应 200：

```json
{
  "accepted": ["evt-1", "evt-2"],
  "rejected": [{ "event_id": "evt-3", "reason": "schema_invalid", "field": "response_ms" }],
  "server_ts": "2026-11-27T12:33:00Z",
  "next_config_etag": "w/abc123"
}
```

- 幂等：同一 `event_id` 重复提交返回 `accepted`，不重复入库。
- 错误码：`400` 请求体错误 / `401` 签名失败 / `403` 设备未配对 / `409` 冲突 / `413` 批量超限 / `429` 限流（返回 `Retry-After`）/ `500`。

### 9.3 `GET /v1/config?device_id=`

下发：题型梯度阈值、单题限时、日时长封顶、周目标词量、小测抽词规则、心跳间隔、`schema_version`。响应带 `ETag`，客户端 304 可复用。

```json
{
  "schema_version": "1.0",
  "limits": { "daily_cap_min": 30, "answer_timeout_ms": { "mc": 30000, "spell": 60000 }, "min_response_ms": 800 },
  "targets": { "new_words_per_day": { "1": 5, "2": 5, "3": 8, "4": 8, "5": 10, "6": 10, "7": 15, "8": 15, "9": 15 } },
  "quiz": { "items": 18, "pass_accuracy": 0.8, "interval_days": 7 },
  "weights": { "time": 20, "newwords": 20, "spell": 30, "mc": 10, "quiz": 20 }
}
```

### 9.4 `GET /v1/students/{student_id}/daily?from=&to=`

服务端权威汇总，供报表与排名，App 不用。返回 `[{date, studied_ms, new_words, review_words, accuracy_spell, accuracy_mc, quiz_accuracy, suspicious_count}]`。

### 9.5 客户端上报策略

| 触发 | 行为 |
|---|---|
| 会话结束 | 立即整批上报 |
| App 进入前台 | 补传队列 |
| 队列 > 50 条 | 立即上报 |
| 失败重试 | 1 min → 5 min → 30 min 指数退避，最多 200 条 / 30 天，超限丢弃最旧并 `device` 事件上报 `dropped_count` |
| 网络 | 仅 WiFi/移动网络均可（不限制，家庭自用） |

---

## 10. 风控清单（服务端执行）

| 编号 | 检测 | 处置 |
|---|---|---|
| S-01 | 单日有效时长 > 30 min | 截断，不告警 |
| S-02 | 单会话答题 < 3 / 平均响应 < 1.5 s | 会话不计时长，标 `suspicious` |
| S-03 | 单题响应 < 800 ms 超 30% | 会话标 `suspicious`，正确率降权 50% |
| S-04 | 连选同一位置（如全 A）> 连续 8 题 | 该段标 `suspicious` |
| S-05 | 时钟偏移 > 10 min | 用 server_ts，事件标 `clock_anomaly` |
| S-06 | 应用签名哈希不在白名单 | 拒收（`403`） |
| S-07 | 设备指纹突变 | 告警，不断号 |
| S-08 | 同 `note_id` 同秒多次作答 | 只取首条 |
| S-09 | 小测期间切屏/熄屏 / root 标记 | 记入 `abnormal`，报表提示，不自动作废 |

原则：只做"标记 + 降权 + 报表提示"，不自动清零；是否作废由家长/考核方决定。

---

## 11. 数据留存与隐私

- 服务端留存：原始事件 24 个月，日汇总永久。
- 本机留存：事件队列 30 天；学习库随 App 数据。
- 本机导出：家长区可导出 `json` 全量事件，便于迁移或核对。
- 无第三方统计 SDK、无广告 SDK、不请求 `READ_PHONE_STATE`、`ACCESS_FINE_LOCATION`、`READ_CONTACTS`。

---

## 12. 里程碑与验收

| 阶段 | 交付 | 验收标准 |
|---|---|---|
| M0 | 编译可安装 APK，跑通一次复习 | 装到 14 Ultra，建一个牌组、导入一个 apkg、复习 10 词、切后台再回、横竖屏不崩 |
| M1 | 词库 + 模板级换脸 | 北京版一年级一个单元完整学完，界面接近主流 App 观感；词条校验脚本 0 error |
| M2 | 事件采集 + 上报 + 考核平台打通 | 学习 10 min 后，平台首页可见时长/词量/两个正确率；断网 5 min 后续传无重无漏 |
| M3 | Reviewer 原生化（Compose）+ 多题型 + 平板横屏两栏 | 全流程无 Anki 原生痕迹；1–2 年级可独立完成一次会话 |
| M4 | 小测 + 风控 + 家长区 + 一周灰度 | 一周内无丢事件；风控标记能正确落到报表 |

---

## 13. 已定 / 待确认

已定（2026-11-27）：初中段教材 = 北师大版新教材（2024 版课标体系）；应用名 = Viki Words；包名 `com.robb.vikiwords`。

| 编号 | 事项 | 状态 |
|---|---|---|
| Q-01 | 初中段教材版本（北师大版） | ✅ 已定 |
| Q-04 | 应用名（Viki Words） | ✅ 已定 |
| Q-02 | 考核平台用什么技术栈、是否要我一起搭 | 待定（不阻塞 M1） |
| Q-03 | 小测频率（周一次 or 双周一次） | 待定（走 `GET /v1/config` 下发，先按周一次实现） |

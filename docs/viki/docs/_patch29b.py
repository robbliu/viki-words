import os

p = '/home/user/Doubao/chats/38457007487606786/viki-latest/docs/viki/docs/音频闸门_SPEC.md'
t = open(p, encoding='utf-8').read()

o = ('> 状态：v1，2026-12-07。L0/L1/L2 已跑通并产出首份报告；L3/L4 脚本就绪但需 PC 环境（faster-whisper + sherpa-onnx）；L5 待实现。')
n = ('> 状态：v2，2026-12-08。L0/L1/L2 已在全库跑通（L2 命中清零）；L3 整词听写在 PC 上跑通、句子级与 L4 基线待跑；'
     'L5 待实现。阈值口径与《SOP》已统一，见 §6。')
assert o in t
t = t.replace(o, n)

o = ('| **L0** | 资产完整性 | 必填字段齐；`audio_us/audio_uk` 文件存在；24000 Hz 单声道；时长超限即失败；`syllable` 去连字符后与 `word` 一致 | ffprobe | 全量 ~5 分钟（`--probe N` 可抽查） |')
n = ('| **L0** | 资产完整性 | 必填字段齐；`audio_us/audio_uk` 文件存在；24000 Hz 单声道；时长超限即失败；`syllable` 去连字符后与 `word` 一致；两个音频字段皆空 = 运行时 TTS 词条，豁免音频检查（见下方口径） | ffprobe（缺则回落 mutagen 读 mp3 头） | 全量 ~5 分钟（`--probe N` 可抽查） |')
assert o in t
t = t.replace(o, n)

o = ('### L1 白名单口径')
n = ('### L0 时长与运行时 TTS 口径\n\n'
     '- 时长（与《SOP》第 24 / 191 / 229 行同一口径）：整词 soft 2.2s / hard 2.8s；短语与整句词条（`word` 含空格）'
     'soft 3.5s / hard 4.5s；音节片段（`audio/syl`）≤ 1.4s。超 soft 记 warn，超 hard 记 fail。\n'
     '- 依据：1178 条 BJ 美音整词实测 min 1.70 / p50 1.94 / p90 2.21 / p95 2.28 / p99 2.74 / max 3.84，'
     '旧 SOP 的「≤1.5s」是 speed 1.0 + 无 trim 时代的遗留，现状 100% 超标，不可作为判据。\n'
     '- **运行时 TTS 词条**：`audio_us` 与 `audio_uk` **同时为空**的整词/短语（当前 BS-7B/8A/8B/9A 共 1468 词），'
     'App 走 VikiSpeaker 现场合成、本就不存在 mp3。L0 不审其音频，只在 `meta.runtime_tts` 记 note；'
     '可读性由 L2（词典覆盖）与 L3（句子级听写）兜住。**只空一边仍判 fail**（那是漏生成的半成品）。\n'
     '  本地要复现旧口径时加 `--strict-audio`。\n\n'
     '### L1 白名单口径')
assert o in t
t = t.replace(o, n, 1)

o = ('- **L3 的 `trailing`/`drop`/`replace` 一律当缺陷**')
n = ('- **运行时 TTS 词条不许借豁免逃审**：音频字段空 ⇒ 该词的读音唯一来源是运行时合成，'
     '所以它的词头必须过 L2（词典可读）、它的例句必须过 L3 句子级；两项任一缺失即视为未覆盖。\n'
     '- **L3 的 `trailing`/`drop`/`replace` 一律当缺陷**')
assert o in t
t = t.replace(o, n)
open(p, 'w', encoding='utf-8').write(t)
print('ok')

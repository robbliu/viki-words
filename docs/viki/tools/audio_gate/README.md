# audio_gate —— Viki Words 音频闸门

规范：`../../docs/音频闸门_SPEC.md`（分层判据、触发矩阵、失败处理纪律）

```
python3 gate.py                        # L0+L1，不需要引擎
python3 gate.py --probe 60             # L0 抽查 60 条
python3 gate.py --levels all --kokoro-dir /path/to/kokoro
python3 gate.py --levels L2 --mode words --lang uk
python3 gate.py --update-golden        # 全过之后刷新 L3 基线
```

| 文件 | 层 | 说明 |
|---|---|---|
| `gate.py` | 入口 | 聚合、报告、退出码（0 过 / 1 失败 / 2 skip） |
| `checks_static.py` | L0 | 词库字段、音频存在与规格、时长、音节与拼写一致 |
| `checks_phoneme.py` | L1 | 音素字符白名单、例句风险分级、合成入口纪律 |
| `checks_asr.py` | L2 | 整词 / 整句听写，与应该读出来的文本比对 |
| `golden.json` | L3 | 黄金集 30 条（词尾增生、无核段、短语、缩写、撇号、专名、长句） |
| `golden_baseline.json` | L3 | 首次全过后由 `--update-golden` 生成 |

依赖：L0 只要 `ffprobe`；L2 需要 `faster_whisper`（`base.en` 是下限，别用 `tiny`）+ `ffmpeg`；句子级另需 `sherpa_onnx` 与 Kokoro 资产（`model.int8.onnx` / `voices.bin` / `tokens.txt` / `espeak-ng-data`）。

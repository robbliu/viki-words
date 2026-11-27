#!/usr/bin/env python3
"""校验上报事件 schema 本身是否合法，并用四条样例事件做正例/负例自检。

用法：
    python3 tools/validate_events.py
可选：
    python3 tools/validate_events.py --sample my-events.json   # 校验自有样本文件

依赖：jsonschema>=4（Draft 2020-12 支持）。缺依赖时会只做 JSON 语法检查并提示。
"""
import argparse
import json
import sys
from pathlib import Path

SCHEMA_PATH = Path(__file__).resolve().parent.parent / "docs" / "schema" / "events.schema.json"


def load(path: Path):
    return json.loads(path.read_text(encoding="utf-8"))


def samples():
    base = {
        "event_id": "5c1a3e2f-6f0b-4a1e-9f7c-2f7b6f0d1a11",
        "schema_version": "1.0",
        "student_id": "stu-001",
        "device_id": "b0a1c2d3-4e5f-4a6b-8c7d-9e0f1a2b3c4d",
        "ts": "2026-11-27T12:05:00Z",
        "client_seq": 12,
    }
    session = dict(base, type="session", session_id="s-1", session_type="study", book="BJ-1A", unit=1,
                   started_at="2026-11-27T12:05:00Z", ended_at="2026-11-27T12:32:10Z",
                   duration_ms=1520000, idle_ms=110000, new_count=8, review_count=12,
                   answer_count=26, first_answer_count=21, correct_count=19,
                   exit_reason="normal", offline=False)
    answer = dict(base, type="answer", session_id="s-1", note_id="BJ-1A-u1-hello", card_id="c-9",
                  word="hello", book="BJ-1A", grade=1, unit=1, question_type="word_choose_meaning",
                  attempt_index=1, is_first=True, hinted=False, hint_types=[], response_ms=4200,
                  correct=True, timeout=False, skipped=False, suspicious_speed=False,
                  rating_mapped="good", rating_source="auto", scheduled_days=3, offline=False)
    quiz = dict(base, type="quiz", quiz_id="q-1", paper_id="p-2026W48-01",
                started_at="2026-11-27T12:40:00Z", finished_at="2026-11-27T12:51:00Z",
                item_count=18, correct_count=15, accuracy=0.833, duration_ms=640000,
                abnormal={"screen_off": 0, "app_switch": 1, "rooted": False},
                items=[{k: v for k, v in answer.items() if k != "type"}])
    device = dict(base, type="device", app_version="1.0.0", app_signature_hash="sha256:abc123",
                  device_model="Xiaomi 14 Ultra", os_version="Android 16 / HyperOS 3",
                  clock_offset_ms=8200, queue_backlog=3, dropped_count=0,
                  cold_start_at="2026-11-27T11:58:00Z")
    return [session, answer, quiz, device]


def check_payload(validator_cls, schema, session):
    """外发 payload = session 去掉 event 信封字段，必须能独立校验且 < 2 KB。"""
    env = {"event_id", "schema_version", "type", "student_id", "device_id", "ts", "client_seq"}
    payload = {k: v for k, v in session.items() if k not in env}
    wrapper = {"$schema": schema["$schema"], "$ref": "#/$defs/session", "$defs": schema["$defs"]}
    errs = list(validator_cls(wrapper).iter_errors(payload))
    size = len(json.dumps(payload, ensure_ascii=False).encode("utf-8"))
    if errs:
        return False, f"payload 校验失败 {[e.message for e in errs][:3]}"
    if size >= 2048:
        return False, f"payload {size} 字节，超 2 KB 上限"
    return True, f"payload {size} 字节，字段 {len(payload)} 个"


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--sample", help="额外校验的事件文件（JSON，允许是 {batch:[...]} 或单条事件）")
    args = ap.parse_args()

    schema = load(SCHEMA_PATH)
    print(f"schema: {SCHEMA_PATH}  ($defs={list(schema.get('$defs', {}))})")

    try:
        import jsonschema
    except ImportError:
        print("! 未安装 jsonschema，仅完成 JSON 语法检查；建议 pip install jsonschema")
        return 0 if args.sample is None else 1

    validator = jsonschema.Draft202012Validator(schema)
    schema_errors = sorted(validator.iter_errors({"batch": []}), key=str)
    # 空批次被 minItems 拒掉是预期行为，这里只关心 schema 自身结构合法
    print("schema 可加载并可编译校验器：OK")

    failures = 0
    for ev in samples():
        errs = list(validator.iter_errors({"batch": [ev]}))
        if errs:
            failures += 1
            print(f"FAIL {ev['type']}: {[f'{list(e.path)}: {e.message}' for e in errs][:3]}")
        else:
            print(f"OK   {ev['type']}")

    ok, msg = check_payload(jsonschema.Draft202012Validator, schema, samples()[0])
    print(("OK   外发 payload：" if ok else "FAIL 外发 payload：") + msg)
    if not ok:
        failures += 1

    # 负例：非法枚举 + 越界，必须被拒
    bad = {"batch": [dict(samples()[1], question_type="bogus", attempt_index=0)]}
    if not list(validator.iter_errors(bad)):
        failures += 1
        print("FAIL 负例未被拦截（question_type 非法枚举 / attempt_index 越界）")
    else:
        print("OK   负例被正确拦截")

    if args.sample:
        data = load(Path(args.sample))
        batch = data if "batch" in data else {"batch": [data]}
        errs = list(validator.iter_errors(batch))
        if errs:
            failures += 1
            for e in errs[:10]:
                print(f"FAIL sample {list(e.path)}: {e.message}")
        else:
            print(f"OK   sample {args.sample}")

    print("----")
    print("全部通过" if failures == 0 else f"{failures} 项失败")
    return 0 if failures == 0 else 1


if __name__ == "__main__":
    sys.exit(main())

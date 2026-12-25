#!/usr/bin/env python3
import json
import re
import pathlib

p = pathlib.Path(r"C:\Users\robb\AppData\Local\Doubao\User Data\Default\.doubao\agent_mode\workspace\.sessions\38457007487606786\agents\m_0cwGi5XhZOb\system\trajectory.jsonl")
calls = []
results = 0
models = set()
sizes = {}
for line in p.read_text(encoding="utf-8", errors="ignore").splitlines():
    if not line.strip():
        continue
    try:
        obj = json.loads(line)
    except json.JSONDecodeError:
        continue
    if obj.get("role") == "assistant" and obj.get("tool_calls"):
        for tc in obj["tool_calls"]:
            if tc["function"]["name"] in ("image_gen", "image_edit"):
                raw_args = tc["function"]["arguments"]
                try:
                    args = json.loads(raw_args) if isinstance(raw_args, str) else raw_args
                except json.JSONDecodeError:
                    args = {}
                req = args.get("request_list") or []
                calls.append((tc["function"]["name"], len(req), args.get("model_version")))
                if args.get("model_version"):
                    models.add(args["model_version"])
    if obj.get("role") == "tool" and isinstance(obj.get("content"), str) and "image_generation_result" in obj["content"]:
        results += obj["content"].count("<image_generation_result")
        for w, h in re.findall(r'pixel_size width="(\d+)" height="(\d+)"', obj["content"]):
            sizes[(int(w), int(h))] = sizes.get((int(w), int(h)), 0) + 1

by_tool = {}
for tool, n, _ in calls:
    by_tool[tool] = by_tool.get(tool, 0) + n
print("calls", len(calls))
print("requests", sum(n for _, n, _ in calls))
print("success_images", results)
print("by_tool", by_tool)
print("models", models)
print("sizes", sizes)

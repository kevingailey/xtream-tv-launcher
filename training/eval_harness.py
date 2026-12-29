#!/usr/bin/env python3
"""Evaluation harness for Xtream TV tool-calling models (OpenAI API or raw LFM2 markup)."""

from __future__ import annotations

import argparse
import ast
import json
import re
import statistics
import time
import urllib.request
from collections import defaultdict
from pathlib import Path
from typing import Any

from tool_schemas import TOOL_NAMES

LFM2_BLOCK_RE = re.compile(r"<\|tool_call_start\|>(.*?)<\|tool_call_end\|>", re.DOTALL)
JSON_TAG_RE = re.compile(r"<tool_call>(.*?)</tool_call>", re.DOTALL)
CALL_NAME_RE = re.compile(r"\s*([A-Za-z_][A-Za-z0-9_]*)\s*\(")


def parse_raw_tool_calls(content: str) -> list[dict[str, Any]]:
    """Parse LFM2 Pythonic or <tool_call> JSON tool calls from assistant text."""
    calls: list[dict[str, Any]] = []
    if not content:
        return calls

    for match in LFM2_BLOCK_RE.finditer(content):
        inner = match.group(1).strip()
        if inner.startswith("[") and inner.endswith("]"):
            inner = inner[1:-1]
        pos = 0
        while pos < len(inner):
            m = CALL_NAME_RE.match(inner, pos)
            if not m:
                break
            fn_name = m.group(1)
            paren_start = m.end() - 1
            depth = 0
            in_str: str | None = None
            escaped = False
            end = paren_start
            while end < len(inner):
                ch = inner[end]
                if escaped:
                    escaped = False
                elif in_str:
                    if ch == "\\":
                        escaped = True
                    elif ch == in_str:
                        in_str = None
                else:
                    if ch in ("'", '"'):
                        in_str = ch
                    elif ch == "(":
                        depth += 1
                    elif ch == ")":
                        depth -= 1
                        if depth == 0:
                            break
                end += 1
            call_expr = inner[m.start(1) : end + 1]
            parsed_args: dict[str, Any] = {}
            try:
                node = ast.parse(call_expr, mode="eval").body
                if isinstance(node, ast.Call):
                    for kw in node.keywords:
                        if kw.arg:
                            parsed_args[kw.arg] = ast.literal_eval(kw.value)
            except Exception:
                # Fallback for JSON literals true/false/null inside Pythonic call
                fixed = (
                    call_expr.replace("=true", "=True")
                    .replace("=false", "=False")
                    .replace("=null", "=None")
                )
                try:
                    node = ast.parse(fixed, mode="eval").body
                    if isinstance(node, ast.Call):
                        for kw in node.keywords:
                            if kw.arg:
                                parsed_args[kw.arg] = ast.literal_eval(kw.value)
                except Exception:
                    pass
            calls.append({"name": fn_name, "arguments": parsed_args})
            pos = end + 1
            while pos < len(inner) and inner[pos] in " ,\n\t":
                pos += 1

    if calls:
        return calls

    for match in JSON_TAG_RE.finditer(content):
        raw = match.group(1).strip()
        try:
            obj = json.loads(raw)
            name = obj.get("name")
            args = obj.get("arguments", {})
            if isinstance(args, str):
                args = json.loads(args)
            if name:
                calls.append({"name": name, "arguments": args if isinstance(args, dict) else {}})
        except Exception:
            continue

    return calls


def normalize_args(args: Any) -> dict[str, Any]:
    if isinstance(args, str):
        try:
            args = json.loads(args)
        except Exception:
            return {}
    if not isinstance(args, dict):
        return {}
    norm: dict[str, Any] = {}
    for k, v in args.items():
        if isinstance(v, str):
            norm[k] = v.strip().lower()
        else:
            norm[k] = v
    return norm


def extract_expected_calls(row: dict[str, Any]) -> list[dict[str, Any]]:
    meta = row.get("meta", {})
    if meta.get("category") == "round2_reply":
        return []
    for msg in row.get("messages", []):
        if msg.get("role") == "assistant" and msg.get("tool_calls"):
            return [
                {
                    "name": tc["function"]["name"],
                    "arguments": normalize_args(tc["function"].get("arguments", "{}")),
                }
                for tc in msg["tool_calls"]
            ]
    return []


def prompt_messages_for_row(row: dict[str, Any]) -> list[dict[str, Any]]:
    msgs = row["messages"]
    if row.get("meta", {}).get("category") == "round2_reply":
        # Everything before the final assistant reply
        return msgs[:-1]
    out: list[dict[str, Any]] = []
    for m in msgs:
        if m["role"] == "assistant":
            break
        out.append(m)
    return out


def call_openai_endpoint(
    base_url: str,
    model: str,
    messages: list[dict[str, Any]],
    tools: list[dict[str, Any]],
    api_key: str,
    timeout: float,
) -> tuple[list[dict[str, Any]], str, float]:
    url = base_url.rstrip("/") + "/chat/completions"
    payload = {
        "model": model,
        "messages": messages,
        "tools": tools,
        "tool_choice": "auto",
        "temperature": 0.1,
        "max_tokens": 256,
    }
    req = urllib.request.Request(
        url,
        data=json.dumps(payload).encode("utf-8"),
        headers={
            "Content-Type": "application/json",
            **({"Authorization": f"Bearer {api_key}"} if api_key else {}),
        },
        method="POST",
    )
    t0 = time.perf_counter()
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        data = json.loads(resp.read().decode("utf-8"))
    elapsed_ms = (time.perf_counter() - t0) * 1000.0
    msg = data["choices"][0]["message"]
    content = msg.get("content") or ""
    tcs = msg.get("tool_calls") or []
    parsed: list[dict[str, Any]] = []
    for tc in tcs:
        fn = tc.get("function") or {}
        parsed.append({"name": fn.get("name", ""), "arguments": normalize_args(fn.get("arguments", "{}"))})
    if not parsed and content:
        parsed = [
            {"name": c["name"], "arguments": normalize_args(c["arguments"])}
            for c in parse_raw_tool_calls(content)
        ]
    return parsed, content, elapsed_ms


def main() -> None:
    parser = argparse.ArgumentParser(description="Evaluate Xtream TV tool-calling accuracy.")
    parser.add_argument("--test-file", type=Path, default=Path("training/data/test.jsonl"))
    parser.add_argument("--base-url", default="http://127.0.0.1:8080/v1")
    parser.add_argument("--model", default="lfm2")
    parser.add_argument("--api-key", default="")
    parser.add_argument("--limit", type=int, default=0)
    parser.add_argument("--timeout", type=float, default=60.0)
    parser.add_argument("--dry-run-oracle", action="store_true")
    args = parser.parse_args()

    rows = [json.loads(line) for line in args.test_file.read_text(encoding="utf-8").splitlines() if line.strip()]
    if args.limit > 0:
        rows = rows[: args.limit]

    known_tools = set(TOOL_NAMES)
    total_tool_cases = 0
    tool_name_ok = 0
    tool_args_ok = 0
    no_tool_cases = 0
    no_tool_fp = 0
    round2_cases = 0
    round2_ok = 0
    latencies: list[float] = []
    per_tool: dict[str, list[bool]] = defaultdict(list)

    for row in rows:
        cat = row.get("meta", {}).get("category", "")
        expected = extract_expected_calls(row)
        for ec in expected:
            if ec["name"] not in known_tools:
                raise AssertionError(f"Unknown expected tool: {ec['name']}")

        if args.dry_run_oracle:
            predicted = expected
            content = row["messages"][-1].get("content", "")
            lat_ms = 0.0
        else:
            predicted, content, lat_ms = call_openai_endpoint(
                base_url=args.base_url,
                model=args.model,
                messages=prompt_messages_for_row(row),
                tools=row["tools"],
                api_key=args.api_key,
                timeout=args.timeout,
            )
            latencies.append(lat_ms)

        if cat == "round2_reply":
            round2_cases += 1
            if not predicted and bool(content.strip()):
                round2_ok += 1
        elif not expected:
            no_tool_cases += 1
            if predicted:
                no_tool_fp += 1
        else:
            total_tool_cases += 1
            exp_names = [c["name"] for c in expected]
            pred_names = [c["name"] for c in predicted]
            name_match = exp_names == pred_names
            if name_match:
                tool_name_ok += 1
            args_match = name_match and all(
                normalize_args(e["arguments"]) == normalize_args(p["arguments"])
                for e, p in zip(expected, predicted)
            )
            if args_match:
                tool_args_ok += 1
            if len(exp_names) == 1:
                per_tool[exp_names[0]].append(name_match)

    print(f"Evaluated {len(rows)} examples (dry_run={args.dry_run_oracle})")
    if total_tool_cases:
        print(f"  Tool-name accuracy : {tool_name_ok}/{total_tool_cases} ({100.0 * tool_name_ok / total_tool_cases:.1f}%)")
        print(f"  Exact-args accuracy: {tool_args_ok}/{total_tool_cases} ({100.0 * tool_args_ok / total_tool_cases:.1f}%)")
    if no_tool_cases:
        print(f"  No-tool FP rate    : {no_tool_fp}/{no_tool_cases} ({100.0 * no_tool_fp / no_tool_cases:.1f}%)")
    if round2_cases:
        print(f"  Round-2 reply OK   : {round2_ok}/{round2_cases} ({100.0 * round2_ok / round2_cases:.1f}%)")
    if latencies:
        s = sorted(latencies)
        p50 = statistics.median(s)
        p95 = s[min(len(s) - 1, int(len(s) * 0.95))]
        print(f"  Latency p50 / p95  : {p50:.0f} ms / {p95:.0f} ms")
    if per_tool:
        print("  Per-tool accuracy:")
        for tname in sorted(per_tool):
            hits = per_tool[tname]
            print(f"    {tname:<20} {sum(hits):>3}/{len(hits):<3} ({100.0 * sum(hits) / len(hits):5.1f}%)")


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
"""Validate 100% parity between AssistantHarness.kt tool definitions and training/tool_schemas.py."""

from __future__ import annotations

import ast
import json
import re
from pathlib import Path

from tool_schemas import LOCAL_CORE_TOOLS, TOOLS_BY_NAME, TOOL_NAMES, shortlist_local_tool_names

ROOT = Path(__file__).resolve().parent.parent
HARNESS_KT = ROOT / "app/src/main/java/com/xtreamtv/launcher/data/assistant/AssistantHarness.kt"
SHORTLISTER_KT = ROOT / "app/src/main/java/com/xtreamtv/launcher/data/assistant/LocalToolShortlister.kt"
TEST_JSONL = ROOT / "training/data/test.jsonl"
NOTEBOOKS = [
    ROOT / "training/master_all_in_one_colab.ipynb",
    ROOT / "training/finetune_lfm2_colab.ipynb",
    ROOT / "training/moonshot_distill_grpo_lfm2_colab.ipynb",
    ROOT / "training/distill_dataset_and_vision_colab.ipynb",
    ROOT / "training/moonshot_tv_vision_vl_colab.ipynb",
    ROOT / "training/finetune_zipformer_asr_colab.ipynb",
    ROOT / "training/train_commercial_classifier_colab.ipynb",
    ROOT / "training/train_system1_router_colab.ipynb",
]


def check_notebook(nb_path: Path) -> int:
    nb = json.loads(nb_path.read_text(encoding="utf-8"))
    assert nb.get("nbformat") == 4, f"{nb_path.name}: unexpected nbformat {nb.get('nbformat')}"
    cells = nb.get("cells")
    assert isinstance(cells, list) and len(cells) >= 6, f"{nb_path.name}: missing expected cells"
    for i, cell in enumerate(cells):
        ctype = cell.get("cell_type")
        assert ctype in ("code", "markdown"), f"{nb_path.name}: bad cell_type at {i}"
        src_lines = cell.get("source")
        assert isinstance(src_lines, list) and len(src_lines) > 0, f"{nb_path.name}: cell {i} empty"
        if ctype == "code":
            # Mask IPython shell/magic lines while preserving line count & indentation
            cleaned = []
            for line in src_lines:
                stripped = line.lstrip()
                if stripped.startswith("!") or stripped.startswith("%"):
                    indent = line[: len(line) - len(stripped)]
                    cleaned.append(f"{indent}pass  # ipython magic\n")
                else:
                    cleaned.append(line)
            code_str = "".join(cleaned)
            try:
                ast.parse(code_str, filename=f"{nb_path.name}#cell{i}")
            except SyntaxError as exc:
                raise AssertionError(f"{nb_path.name} cell {i} SyntaxError: {exc}") from exc
    return len(cells)


def parse_kotlin_core_tools(source: str) -> list[str]:
    m = re.search(r"val CORE_TOOLS:\s*List<String>\s*=\s*listOf\((.*?)\)", source, re.DOTALL)
    if not m:
        return []
    return re.findall(r'"([^"]+)"', m.group(1))


def parse_kotlin_tools(source: str) -> dict[str, list[str]]:
    start = source.index("private fun buildToolsSchema()")
    end = source.index("private fun gameStatsSummaryToJsonObject", start)
    block = source[start:end]

    tools: dict[str, list[str]] = {}
    for match in re.finditer(r"add\(toolDef\((.*?)\n        \)\)", block, re.DOTALL):
        body = match.group(1)
        name_m = re.search(r'name\s*=\s*"([^"]+)"', body)
        if not name_m:
            continue
        name = name_m.group(1)
        req_m = re.search(r"required\s*=\s*(?:listOf\((.*?)\)|emptyList\(\))", body, re.DOTALL)
        required: list[str] = []
        if req_m and req_m.group(1):
            required = re.findall(r'"([^"]+)"', req_m.group(1))
        tools[name] = required
    return tools


def main() -> None:
    kt_tools = parse_kotlin_tools(HARNESS_KT.read_text(encoding="utf-8"))
    py_names = set(TOOL_NAMES)
    kt_names = set(kt_tools.keys())

    assert len(kt_names) == 36, f"Expected 36 Kotlin tools, found {len(kt_names)}: {sorted(kt_names)}"
    assert py_names == kt_names, (
        f"Tool name mismatch!\n  missing in py: {sorted(kt_names - py_names)}\n  extra in py: {sorted(py_names - kt_names)}"
    )

    for name, kt_req in sorted(kt_tools.items()):
        py_req = TOOLS_BY_NAME[name]["function"]["parameters"].get("required", [])
        assert sorted(py_req) == sorted(kt_req), (
            f"Required args mismatch for {name}: py={py_req} vs kt={kt_req}"
        )

    print(f"OK: {len(kt_names)}/36 tools match AssistantHarness.kt (names + required args).")
    kt_core = parse_kotlin_core_tools(SHORTLISTER_KT.read_text(encoding="utf-8"))
    assert kt_core == LOCAL_CORE_TOOLS, f"CORE_TOOLS mismatch: kt={kt_core} vs py={LOCAL_CORE_TOOLS}"
    print(f"OK: LOCAL_CORE_TOOLS matches LocalToolShortlister.kt ({len(kt_core)} core tools).")

    if TEST_JSONL.exists():
        rows = [json.loads(line) for line in TEST_JSONL.read_text(encoding="utf-8").splitlines() if line.strip()]
        total_expected = 0
        hits = 0
        missed_samples: list[tuple[list[str], str, list[str]]] = []
        max_tools_seen = 0
        for r in rows:
            max_tools_seen = max(max_tools_seen, len(r.get("tools", [])))
            expected = r.get("meta", {}).get("expected_tools", [])
            if not expected:
                continue
            user_text = next((m["content"] for m in r["messages"] if m["role"] == "user"), "")
            shortlisted = shortlist_local_tool_names(user_text)
            total_expected += 1
            missing = [t for t in expected if t not in shortlisted]
            if not missing:
                hits += 1
            elif len(missed_samples) < 12:
                missed_samples.append((missing, user_text, sorted(shortlisted)))
        recall = (100.0 * hits / max(1, total_expected))
        print(f"Shortlist zero-hint recall on test.jsonl: {hits}/{total_expected} ({recall:.1f}%), max_tools_in_row={max_tools_seen}")
        if missed_samples:
            print("Missed samples:")
            for missing, ut, _ in missed_samples:
                print(f"  missing={missing} | user={ut!r}")
        assert recall >= 98.0, f"Shortlist recall {recall:.1f}% is below 98.0%!"

    for nb_path in NOTEBOOKS:
        count = check_notebook(nb_path)
        print(f"OK: {nb_path.name} is valid nbformat v4 ({count} cells, AST clean).")


if __name__ == "__main__":
    main()

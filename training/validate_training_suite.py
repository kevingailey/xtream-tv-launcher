#!/usr/bin/env python3
"""Validate 100% parity between AssistantHarness.kt tool definitions and training/tool_schemas.py."""

from __future__ import annotations

import json
import re
from pathlib import Path

from tool_schemas import TOOLS_BY_NAME, TOOL_NAMES

ROOT = Path(__file__).resolve().parent.parent
HARNESS_KT = ROOT / "app/src/main/java/com/xtreamtv/launcher/data/assistant/AssistantHarness.kt"
NOTEBOOK = ROOT / "training/finetune_lfm2_colab.ipynb"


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

    assert len(kt_names) == 26, f"Expected 26 Kotlin tools, found {len(kt_names)}: {sorted(kt_names)}"
    assert py_names == kt_names, (
        f"Tool name mismatch!\n  missing in py: {sorted(kt_names - py_names)}\n  extra in py: {sorted(py_names - kt_names)}"
    )

    for name, kt_req in sorted(kt_tools.items()):
        py_req = TOOLS_BY_NAME[name]["function"]["parameters"].get("required", [])
        assert sorted(py_req) == sorted(kt_req), (
            f"Required args mismatch for {name}: py={py_req} vs kt={kt_req}"
        )

    nb = json.loads(NOTEBOOK.read_text(encoding="utf-8"))
    assert nb.get("nbformat") == 4, f"Unexpected nbformat: {nb.get('nbformat')}"
    assert isinstance(nb.get("cells"), list) and len(nb["cells"]) >= 6, "Notebook missing expected cells"
    for i, cell in enumerate(nb["cells"]):
        assert cell.get("cell_type") in ("code", "markdown"), f"Bad cell_type at {i}"
        assert isinstance(cell.get("source"), list), f"Cell {i} source must be list"

    print(f"OK: {len(kt_names)}/26 tools match AssistantHarness.kt (names + required args).")
    print(f"OK: {NOTEBOOK.name} is valid nbformat v4 ({len(nb['cells'])} cells).")


if __name__ == "__main__":
    main()

# Xtream TV Launcher — LFM2 Tool-Calling Fine-Tuning (`training/`)

Fine-tune **Liquid AI `LFM2.5-VL-450M`** (default — tool calling + frozen SigLIP2 screen/OCR vision), **`LFM2.5-350M`** (text-only), or **`LFM2-700M`** on the exact **36 harness tools (v2)** in `AssistantHarness.kt`.

## Files
- `tool_schemas.py` — Exact 36 tool JSON schemas, deterministic local 10–14 tool shortlister (`shortlist_local_tools`, mirroring `LocalToolShortlister.kt`), and KV-cache-friendly system prompt (including conditional static list injection, `SOUL.md` digest, Layer-2 ambient footer, and live captions tail).
- `generate_dataset.py` — Zero-dependency deterministic dataset generator producing shortlisted 10–14 tool rows matching on-device inference (single-turn tools, Round-2 compact spoken replies, multi-tool commands, and no-tool/clarification examples).
- `eval_harness.py` — Evaluator supporting both OpenAI `tool_calls` and raw LFM2 `<|tool_call_start|>[...]<|tool_call_end|>` / `<tool_call>{...}</tool_call>` output.
- `validate_training_suite.py` — Asserts 36/36 parity with `AssistantHarness.kt`, `LOCAL_CORE_TOOLS` parity with `LocalToolShortlister.kt`, zero-hint shortlist recall (`>= 98%`) on `test.jsonl`, and valid notebook JSON.
- `finetune_lfm2_colab.ipynb` — Turnkey Google Colab notebook (T4 / L4 / A100) using `MAX_SEQ_LEN = 2560` (zero truncation for shortlisted Round-1/Round-2 rows; runtime `-c 6144` safety headroom on device), exact tokenizer length audit, and GGUF export.

## Quick Local Check
```bash
python3 training/validate_training_suite.py
python3 training/generate_dataset.py --out-dir training/data
python3 training/eval_harness.py --test-file training/data/test.jsonl --dry-run-oracle
```

## Deploying Your Trained GGUF
1. Open `training/finetune_lfm2_colab.ipynb` in Google Colab (T4 or L4 GPU).
2. Run all cells — takes ~15–25 minutes for `LFM2-350M` (`Q4_K_M`, ~230–260 MB).
3. Either:
   - Host the `.gguf` on a Tailnet HTTP server or Hugging Face repo, paste the URL in **Settings → Voice Assistant → On-Device LLM GGUF URL**, tap **Download GGUF**, and pick **Chat: On-Device (LFM2)**.
   - Push straight to the Fire TV Stick over ADB:
     ```bash
     adb push lfm2-350m-xtream-q4_k_m.gguf /data/local/tmp/model.gguf
     adb shell "run-as com.xtreamtv.launcher sh -c 'mkdir -p files/ai_llm && cp /data/local/tmp/model.gguf files/ai_llm/'"
     ```
   - Load into **Ollama** on your Tailnet server using the `Modelfile` printed at the end of the notebook.

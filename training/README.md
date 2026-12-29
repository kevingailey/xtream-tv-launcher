# Xtream TV Launcher — LFM2 Tool-Calling Fine-Tuning (`training/`)

Fine-tune **Liquid AI `LFM2.5-VL-450M`** (default — tool calling + frozen SigLIP2 screen/OCR vision), **`LFM2.5-350M`** (text-only), or **`LFM2-700M`** on the exact **36 harness tools (v2)** in `AssistantHarness.kt`.

## Files
- `tool_schemas.py` — Exact 36 tool JSON schemas, deterministic local 10–14 tool shortlister (`shortlist_local_tools`, mirroring `LocalToolShortlister.kt`), and KV-cache-friendly system prompt (including conditional static list injection, `SOUL.md` digest, Layer-2 ambient footer, and live captions tail).
- `generate_dataset.py` — Zero-dependency deterministic dataset generator producing shortlisted 10–14 tool rows matching on-device inference (single-turn tools, Round-2 compact spoken replies, multi-tool commands, and no-tool/clarification examples).
- `eval_harness.py` — Evaluator supporting both OpenAI `tool_calls` and raw LFM2 `<|tool_call_start|>[...]<|tool_call_end|>` / `<tool_call>{...}</tool_call>` output.
- `validate_training_suite.py` — Asserts 36/36 parity with `AssistantHarness.kt`, `LOCAL_CORE_TOOLS` parity with `LocalToolShortlister.kt`, zero-hint shortlist recall (`>= 98%`) on `test.jsonl`, and nbformat v4 + Python AST validity across all 4 notebooks.

## Recommended: One-Click All-in-One Pipeline (Set It & Forget It)
- **`master_all_in_one_colab.ipynb`** — Mounts Google Drive upfront, auto-resumes completed stages if disconnected, isolates errors, and runs **all 8 stages** in order (`Qwen4-35B-A3B` distillation → `LFM2-2.6B` teacher SFT → same-tokenizer JSD logit KD → GRPO RL → CUDA `llama-imatrix` + live `llama-server` Quant Arena → Chromium TV Vision polish → `<500 KB` Multimodal INT8 ONNX classifier → `Zipformer-20M` TV/sports corpus & WER bench).
- **[Open Master All-in-One in Colab](https://colab.research.google.com/github/kevingailey/xtream-tv-launcher/blob/main/training/master_all_in_one_colab.ipynb)**

## Colab Notebooks (Use Extra Credits for Maximum On-Device Performance)
| Notebook | Purpose | GPU | Outputs | Launch |
|---|---|---|---|---|
| `moonshot_distill_grpo_lfm2_colab.ipynb` | **Moonshot #1:** `LFM2-2.6B` Teacher SFT → same-tokenizer JSD logit KD into `LFM2.5-VL-450M` → GRPO RL → CUDA `llama-imatrix` + live `llama-server` Quant Arena | A100 80GB (or 40GB/L4) | Student GGUFs (`Q4_K_M`, `IQ4_XS`, `Q3_K_M`) + `mmproj-Q5_K` + `2.6B` teacher GGUF | [Open in Colab](https://colab.research.google.com/github/kevingailey/xtream-tv-launcher/blob/main/training/moonshot_distill_grpo_lfm2_colab.ipynb) |
| `finetune_zipformer_asr_colab.ipynb` | **Moonshot #2:** Multi-voice Edge-TTS sports + LibriSpeech/GigaSpeech + broadcast/crowd noise `Zipformer-20M` Lhotse CutSet pipeline + hotwords & WER bench | A100 / L4 | Lhotse cuts + `tv_sports_hotwords.txt` + `icefall` INT8 ONNX recipe | [Open in Colab](https://colab.research.google.com/github/kevingailey/xtream-tv-launcher/blob/main/training/finetune_zipformer_asr_colab.ipynb) |
| `moonshot_tv_vision_vl_colab.ipynb` | **Moonshot #3:** Headless Chromium (Playwright) `512×288` broadcast frame renderer (scorebugs, chyrons, ads, movie cards) + top-4 SigLIP2 & projector tuning | A100 / L4 | TV Vision `LFM2.5-VL-450M` HF checkpoint | [Open in Colab](https://colab.research.google.com/github/kevingailey/xtream-tv-launcher/blob/main/training/moonshot_tv_vision_vl_colab.ipynb) |
| `train_commercial_classifier_colab.ipynb` | **Moonshot #4:** `<500 KB` INT8 ONNX **multimodal** (20-dim audio + FNV-1a caption + 4-dim frame luma) classifier with 30% modality dropout (`<1 ms` CPU) | T4 / CPU | `commercial_highlight_multimodal_int8.onnx` + `meta.json` | [Open in Colab](https://colab.research.google.com/github/kevingailey/xtream-tv-launcher/blob/main/training/train_commercial_classifier_colab.ipynb) |
| `finetune_lfm2_colab.ipynb` | Fast single-stage Auto Full-FT / LoRA (TRL v5 safe) + Self-Mined DPO + CUDA `llama-imatrix` + lean `mmproj-Q5_K` | L4 / A100 (or T4) | Quantized GGUFs + `mmproj` | [Open in Colab](https://colab.research.google.com/github/kevingailey/xtream-tv-launcher/blob/main/training/finetune_lfm2_colab.ipynb) |
| `distill_dataset_and_vision_colab.ipynb` | **`Qwen4-35B-A3B`** teacher text distillation (`FP8` on H100 / `unsloth/Qwen4-35B-A3B-GGUF` via CUDA `llama-server` on A100/L4) + optional Pillow scorebug Stage-2 | H100 / A100 / L4 | `distilled_train.jsonl` + Stage-B HF checkpoint | [Open in Colab](https://colab.research.google.com/github/kevingailey/xtream-tv-launcher/blob/main/training/distill_dataset_and_vision_colab.ipynb) |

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

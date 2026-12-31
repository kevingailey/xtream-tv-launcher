#!/usr/bin/env python3
"""Generate training/train_system1_router_colab.ipynb cleanly."""
import json
from pathlib import Path

def md_cell(text: str) -> dict:
    lines = text.splitlines(keepends=True)
    return {"cell_type": "markdown", "metadata": {}, "source": lines}

def code_cell(code: str) -> dict:
    lines = code.splitlines(keepends=True)
    return {"cell_type": "code", "execution_count": None, "metadata": {}, "outputs": [], "source": lines}

cells = [
    md_cell("""# Xtream TV Launcher — System-1 Cognitive Router (`SRT1` INT8)

Trains a tiny **~198 KB pure-Kotlin INT8 MLP** (`< 0.15 ms` inference on Fire TV Stick) that decides on every voice/harness request whether to run **locally** on `LFM2.5-VL-450M` (`LOCAL_LFM`, ~4 s, $0, offline) or escalate to your **OpenAI-compatible cloud API** (`CLOUD_API`, multi-step reasoning, deep synthesis, trivia).

**What makes it model-aware:**
- Optionally runs your actual fine-tuned `lfm2.5-vl-450m-grpo-hf` (or `kd-hf`) checkpoint on `datasets/distilled_train.jsonl` from Drive — queries 450M nails get labeled `LOCAL`, and misses get labeled `CLOUD`.
- Blends in balanced System-1 TV commands + hard System-2 compound/reasoning/long-context queries.
- Exports **`system1_router_int8.bin`** (`SRT1` format) ready to hot-load via `adb push` into `files/ai_llm/` **with zero APK rebuild**.
"""),
    code_cell("""# Cell 1: Mount Drive & install lightweight deps
from pathlib import Path
try:
    from google.colab import drive
    drive.mount('/content/drive')
except Exception as e:
    print('Skipping Drive mount:', e)

!pip install -q torch numpy scikit-learn transformers accelerate
"""),
    code_cell("""# Cell 2: Config
DRIVE_ROOT = Path('/content/drive/MyDrive/xtream-tv-models/master_run')
OUT_DIR = DRIVE_ROOT / 'system1_router'
OUT_DIR.mkdir(parents=True, exist_ok=True)

DATASET_PATH = DRIVE_ROOT / 'datasets/distilled_train.jsonl'
MODEL_CANDIDATES = [
    DRIVE_ROOT / 'lfm2.5-vl-450m-grpo-hf',
    DRIVE_ROOT / 'lfm2.5-vl-450m-kd-hf',
    DRIVE_ROOT / 'tv_vision_hf',
]

RUN_EMPIRICAL_450M_EVAL = True
EMPIRICAL_EVAL_SAMPLES = 400
SYNTHETIC_S1_SAMPLES = 2200
SYNTHETIC_S2_SAMPLES = 2600
EPOCHS = 14
BATCH_SIZE = 128
LR = 3e-3
DEFAULT_LOCAL_THRESHOLD = 0.72

BUCKETS = 8192
MAX_LEN = 48
EMB_DIM = 24
FEAT_DIM = 8
FEAT_OUT = 16
HIDDEN_DIM = 32
NUM_CLASSES = 2  # 0 = LOCAL_LFM, 1 = CLOUD_API
print('Output dir:', OUT_DIR)
"""),
    code_cell("""# Cell 3: Exact 1:1 feature extractor matching System1Router.kt
import re
import numpy as np

TOKEN_RE = re.compile(r"[a-z0-9']+")
COMPOUND_RE = re.compile(r"\\b(?:and\\s+then|then|also|plus|after\\s+that|as\\s+well\\s+as)\\b")
AND_RE = re.compile(r"\\band\\b")

def fnv1a_1based(token: str, buckets: int = BUCKETS) -> int:
    h = 2166136261
    for b in token.encode('utf-8'):
        h = ((h ^ b) * 16777619) & 0xFFFFFFFF
    return 1 + (h % (buckets - 1))

def encode_text(text: str) -> list[int]:
    ws = TOKEN_RE.findall(text.lower())
    feats = list(ws[:MAX_LEN])
    j = 0
    while j + 1 < len(ws) and len(feats) < MAX_LEN:
        feats.append(f"{ws[j]}_{ws[j + 1]}")
        j += 1
    ids = [fnv1a_1based(tok) for tok in feats[:MAX_LEN]]
    return ids + [0] * (MAX_LEN - len(ids))

def extract_context_features(
    query: str,
    shortlisted_tool_count: int = 10,
    is_visual: bool = False,
    is_multi_frame: bool = False,
    history_depth: int = 0,
    has_long_transcript: bool = False,
    is_local_warm: bool = True,
) -> list[float]:
    low = query.strip().lower()
    words = TOKEN_RE.findall(low)
    wc = len(words)
    conj = len(COMPOUND_RE.findall(low))
    if wc >= 9:
        conj += len(AND_RE.findall(low.replace('and then', ' ')))
    return [
        min(max(wc / 20.0, 0.0), 2.0),
        min(max(shortlisted_tool_count / 14.0, 0.0), 1.5),
        min(max(conj / 3.0, 0.0), 1.5),
        1.0 if is_visual else 0.0,
        1.0 if is_multi_frame else 0.0,
        min(max(history_depth / 6.0, 0.0), 1.5),
        1.0 if has_long_transcript else 0.0,
        1.0 if is_local_warm else 0.0,
    ]

print('fnv1a("touchdown") =', fnv1a_1based('touchdown'))
"""),
    code_cell("""# Cell 4: Optional model-aware empirical labeling on trained LFM2.5-VL-450M
import json
import random

empirical_rows = []
ckpt = next((p for p in MODEL_CANDIDATES if (p / 'config.json').exists()), None)

if RUN_EMPIRICAL_450M_EVAL and ckpt is not None and DATASET_PATH.exists():
    import torch
    from transformers import AutoModelForImageTextToText, AutoTokenizer
    print('Loading student checkpoint for empirical labeling:', ckpt)
    rows = [json.loads(line) for line in DATASET_PATH.read_text(encoding='utf-8').splitlines() if line.strip()]
    rng = random.Random(42)
    rng.shuffle(rows)
    sample = rows[:EMPIRICAL_EVAL_SAMPLES]

    tok = AutoTokenizer.from_pretrained(str(ckpt))
    model = AutoModelForImageTextToText.from_pretrained(str(ckpt), device_map='auto', torch_dtype=torch.bfloat16)
    model.eval()

    ok_count = 0
    for r in sample:
        msgs = r.get('messages', [])
        user_msg = next((m.get('content', '') for m in msgs if m.get('role') == 'user'), '')
        asst_msg = next((m.get('content', '') for m in msgs if m.get('role') == 'assistant'), '')
        if not isinstance(user_msg, str) or not user_msg.strip():
            continue
        expected_tool = ''
        m = re.search(r'"name"\\s*:\\s*"([^"]+)"', str(asst_msg))
        if m:
            expected_tool = m.group(1)
        prompt = tok.apply_chat_template([{'role': 'user', 'content': user_msg}], tokenize=False, add_generation_prompt=True)
        enc = tok(prompt, return_tensors='pt').to(model.device)
        with torch.no_grad():
            out = model.generate(**enc, max_new_tokens=96, do_sample=False)
        gen = tok.decode(out[0][enc['input_ids'].shape[1]:], skip_special_tokens=True)
        matched = (expected_tool in gen) if expected_tool else (len(gen.strip()) > 3)
        if matched:
            ok_count += 1
        label = 0 if matched else 1  # 0 = LOCAL_LFM, 1 = CLOUD_API
        feats = extract_context_features(
            user_msg,
            shortlisted_tool_count=rng.randint(8, 14),
            is_visual=any(k in user_msg.lower() for k in ['screen', 'jersey', 'chyron', 'scorebug']),
            history_depth=rng.randint(0, 4),
            is_local_warm=True,
        )
        empirical_rows.append((user_msg, feats, label))
    del model
    torch.cuda.empty_cache()
    print(f'Empirical 450M labeling done: {len(empirical_rows)} rows, pass={ok_count} ({100*ok_count/max(1,len(empirical_rows)):.1f}%)')
else:
    print('Skipping empirical eval (checkpoint or dataset not found on Drive). Proceeding with rich synthetic dataset.')
"""),
    code_cell("""# Cell 5: Balanced Synthetic System-1 (LOCAL) & Hard System-2 (CLOUD) Dataset
rng = random.Random(2026)

S1_TEMPLATES = [
    "tune to {ch}", "switch to {ch}", "put on {ch}", "channel up", "channel down",
    "go back to the previous channel", "what's the {team} score", "is the {team} game on",
    "show me {league} scores", "stats for the {team} game", "pin the {team} score",
    "remind me when {team} plays", "set a sleep timer for {n} minutes", "pause playback",
    "rewind {n} seconds", "skip ahead {n} minutes", "skip this commercial",
    "turn on subtitles", "turn off AI captions", "change caption size to large",
    "search the guide for {show}", "what's on {ch} tonight", "open {app}",
    "run my {routine} routine", "trigger the {hook} webhook", "what time is it",
    "what's the scorebug say", "read the chyron", "who's winning right now",
    "add {team} to my favorite teams", "restart this show", "what did they just say",
    "catch me up on the game", "check network diagnostics", "show my reminders",
    "turn on night mode audio", "switch audio to Spanish", "bookmark this moment",
]
S2_TEMPLATES = [
    "check when the {team} play next and then set a reminder and also trigger my {hook} webhook",
    "compare the {team} offense this season against their last five playoff appearances",
    "summarize the main arguments and subtle counterpoints from the last 20 minutes of this broadcast",
    "explain why {concept} matters in the context of what they are debating right now",
    "who directed this movie and give me a detailed filmography of the lead actor plus similar thrillers",
    "what happened in the last 25 minutes leading up to this scene and why is that character angry",
    "recommend some slow-burn sci-fi shows like Blade Runner and also tell me which streaming app has them",
    "find the {team} game, check their win probability, pin the score, and then text my webhook if it is close",
    "analyze the coaching strategy in this fourth quarter and compare it to last week's loss",
    "give me a deep dive into the history of {concept} and how it evolved over the past decade",
    "what was that graphic they showed two minutes ago compared to the stat card from before the break",
    "write a short trivia quiz based on what we have been watching for the last half hour",
    "search the guide for tonight's movies, compare their plots and directors, and pick the best one for date night",
    "explain the difference between {concept} and the rule the referee just called on the field",
    "why did the director choose that ending and what are the major fan theories about the sequel",
    "if {team} wins tonight, what does that mean for their playoff seeding and tiebreakers",
]

CHS = ["ESPN", "ESPN2", "NBC", "CBS", "FOX", "TNT", "TBS", "HBO", "CNN", "ABC", "NFL Network", "MLB Network"]
TEAMS = ["Broncos", "Nuggets", "Avalanche", "Lakers", "Celtics", "Chiefs", "Cowboys", "Yankees", "Dodgers", "Blues"]
LEAGUES = ["NFL", "NBA", "MLB", "NHL", "NCAAF"]
SHOWS = ["SportsCenter", "Severance", "The Bear", "60 Minutes", "Planet Earth", "Jeopardy"]
APPS = ["Netflix", "Prime Video", "Disney+", "HBO Max", "Paramount+", "MLB"]
ROUTINES = ["game day", "movie night", "bedtime", "morning news"]
HOOKS = ["game lights", "dim living room", "movie mode", "intermission"]
CONCEPTS = ["zone coverage", "salary cap apron", "offside trap", "filibuster", "quantitative easing", "quantum tunneling"]

def fill(t: str) -> str:
    return t.format(
        ch=rng.choice(CHS), team=rng.choice(TEAMS), league=rng.choice(LEAGUES),
        n=rng.choice([10, 15, 20, 30, 45, 60]), show=rng.choice(SHOWS),
        app=rng.choice(APPS), routine=rng.choice(ROUTINES), hook=rng.choice(HOOKS),
        concept=rng.choice(CONCEPTS),
    )

dataset = list(empirical_rows)
for _ in range(SYNTHETIC_S1_SAMPLES):
    q = fill(rng.choice(S1_TEMPLATES))
    is_vis = any(k in q for k in ["scorebug", "chyron"])
    feats = extract_context_features(
        q,
        shortlisted_tool_count=rng.randint(6, 12),
        is_visual=is_vis,
        is_multi_frame=False,
        history_depth=rng.randint(0, 3),
        has_long_transcript=False,
        is_local_warm=rng.random() < 0.75,
    )
    dataset.append((q, feats, 0))

for _ in range(SYNTHETIC_S2_SAMPLES):
    q = fill(rng.choice(S2_TEMPLATES))
    is_mf = any(k in q for k in ["two minutes ago", "before the break", "compared to the stat"])
    is_lt = any(k in q for k in ["last 20 minutes", "last 25 minutes", "last half hour", "summarize"])
    feats = extract_context_features(
        q,
        shortlisted_tool_count=rng.randint(10, 14),
        is_visual=is_mf,
        is_multi_frame=is_mf,
        history_depth=rng.randint(1, 6),
        has_long_transcript=is_lt,
        is_local_warm=rng.random() < 0.6,
    )
    dataset.append((q, feats, 1))

rng.shuffle(dataset)
split = int(0.85 * len(dataset))
train_rows, val_rows = dataset[:split], dataset[split:]
print(f"Total={len(dataset)} train={len(train_rows)} val={len(val_rows)} local_share={sum(1 for r in dataset if r[2]==0)/len(dataset):.2%}")
"""),
    code_cell("""# Cell 6: Train TinySystem1Router PyTorch MLP
import torch
import torch.nn as nn
from torch.utils.data import TensorDataset, DataLoader
from sklearn.metrics import accuracy_score, f1_score, roc_auc_score, confusion_matrix

def to_tensors(rows):
    xt = torch.tensor([encode_text(r[0]) for r in rows], dtype=torch.long)
    xf = torch.tensor([r[1] for r in rows], dtype=torch.float32)
    yy = torch.tensor([r[2] for r in rows], dtype=torch.long)
    return xt, xf, yy

Xt_tr, Xf_tr, y_tr = to_tensors(train_rows)
Xt_va, Xf_va, y_va = to_tensors(val_rows)

class TinySystem1Router(nn.Module):
    def __init__(self):
        super().__init__()
        self.emb = nn.Embedding(BUCKETS, EMB_DIM, padding_idx=0)
        self.fn = nn.LayerNorm(FEAT_DIM)
        self.ff = nn.Linear(FEAT_DIM, FEAT_OUT)
        self.hd0 = nn.Linear(EMB_DIM + FEAT_OUT, HIDDEN_DIM)
        self.hd2 = nn.Linear(HIDDEN_DIM, NUM_CLASSES)

    def forward(self, ids, feats):
        m = (ids != 0).unsqueeze(-1).float()
        tv = (self.emb(ids) * m).sum(1) / m.sum(1).clamp(min=1.0)
        fv = torch.relu(self.ff(self.fn(feats)))
        h = torch.relu(self.hd0(torch.cat([tv, fv], dim=-1)))
        return self.hd2(h)

dev = 'cuda' if torch.cuda.is_available() else 'cpu'
net = TinySystem1Router().to(dev)
opt = torch.optim.AdamW(net.parameters(), lr=LR, weight_decay=1e-2)
dl = DataLoader(TensorDataset(Xt_tr, Xf_tr, y_tr), batch_size=BATCH_SIZE, shuffle=True)

for ep in range(1, EPOCHS + 1):
    net.train()
    for bt, bf, by in dl:
        bt, bf, by = bt.to(dev), bf.to(dev), by.to(dev)
        loss = nn.CrossEntropyLoss()(net(bt, bf), by)
        opt.zero_grad()
        loss.backward()
        opt.step()

net.eval()
with torch.no_grad():
    probs_va = torch.softmax(net(Xt_va.to(dev), Xf_va.to(dev)), dim=-1).cpu().numpy()
p_local = probs_va[:, 0]
p_cloud = probs_va[:, 1]
y_true = y_va.numpy()
preds = (p_local < DEFAULT_LOCAL_THRESHOLD).astype(int)
print(f"Val Accuracy (@{DEFAULT_LOCAL_THRESHOLD:.2f}): {accuracy_score(y_true, preds):.4f}")
print(f"Val F1 (cloud): {f1_score(y_true, preds):.4f}")
print(f"Val ROC-AUC: {roc_auc_score(y_true, p_cloud):.4f}")
print("Confusion Matrix [rows=true(LOCAL,CLOUD), cols=pred]:\\n", confusion_matrix(y_true, preds))
"""),
    code_cell("""# Cell 7: Quantize to UINT8 SRT1 binary, verify parity & print ADB push command
import json, math, struct

net_cpu = net.cpu().eval()

def quantize_u8(arr: np.ndarray) -> tuple[float, int, bytes]:
    mn = float(arr.min())
    mx = float(arr.max())
    if mx <= mn:
        return 1.0, 0, bytes(arr.size)
    scale = (mx - mn) / 255.0
    zp = int(round(-mn / scale))
    zp = max(0, min(255, zp))
    q = np.clip(np.round(arr / scale) + zp, 0, 255).astype(np.uint8)
    return float(scale), int(zp), q.tobytes()

fn_w = net_cpu.fn.weight.detach().numpy().astype(np.float32)
fn_b = net_cpu.fn.bias.detach().numpy().astype(np.float32)
# PyTorch Linear stores [out, in]; SRT1 stores [in, out] (transposed)
q_emb = quantize_u8(net_cpu.emb.weight.detach().numpy().astype(np.float32))
q_ff = quantize_u8(net_cpu.ff.weight.detach().numpy().T.astype(np.float32))
q_hd0 = quantize_u8(net_cpu.hd0.weight.detach().numpy().T.astype(np.float32))
q_hd2 = quantize_u8(net_cpu.hd2.weight.detach().numpy().T.astype(np.float32))

b_ff = net_cpu.ff.bias.detach().numpy().astype(np.float32)
b_hd0 = net_cpu.hd0.bias.detach().numpy().astype(np.float32)
b_hd2 = net_cpu.hd2.bias.detach().numpy().astype(np.float32)

blob = bytearray()
blob.extend(b'SRT1')
blob.extend(struct.pack('<7if', 1, BUCKETS, EMB_DIM, FEAT_DIM, FEAT_OUT, HIDDEN_DIM, NUM_CLASSES, float(DEFAULT_LOCAL_THRESHOLD)))
blob.extend(fn_w.tobytes())
blob.extend(fn_b.tobytes())
for sc, zp, raw in [q_emb, q_ff, q_hd0, q_hd2]:
    blob.extend(struct.pack('<fB', sc, zp))
    blob.extend(raw)
blob.extend(b_ff.tobytes())
blob.extend(b_hd0.tobytes())
blob.extend(b_hd2.tobytes())

bin_path = OUT_DIR / 'system1_router_int8.bin'
bin_path.write_bytes(blob)
(OUT_DIR / 'system1_router_meta.json').write_text(json.dumps({
    'format': 'SRT1',
    'version': 1,
    'buckets': BUCKETS,
    'embDim': EMB_DIM,
    'featDim': FEAT_DIM,
    'featOut': FEAT_OUT,
    'hiddenDim': HIDDEN_DIM,
    'numClasses': NUM_CLASSES,
    'localThreshold': DEFAULT_LOCAL_THRESHOLD,
    'classes': ['LOCAL_LFM', 'CLOUD_API'],
    'empiricalRows': len(empirical_rows),
    'bytes': len(blob),
}, indent=2), encoding='utf-8')
print(f"Wrote {bin_path} ({len(blob):,} bytes)")

# Pure-Python SRT1 parity sanity check
def infer_srt1(text: str, feats: list[float]) -> float:
    ids = [i for i in encode_text(text) if i != 0]
    es, ez, er = q_emb
    tv = [0.0] * EMB_DIM
    if ids:
        for tid in ids:
            off = tid * EMB_DIM
            for d in range(EMB_DIM):
                tv[d] += (er[off + d] - ez) * es
        tv = [x / len(ids) for x in tv]
    m = sum(feats) / len(feats)
    var = sum((x - m) ** 2 for x in feats) / len(feats)
    inv_s = 1.0 / math.sqrt(var + 1e-5)
    nf = [(feats[i] - m) * inv_s * float(fn_w[i]) + float(fn_b[i]) for i in range(FEAT_DIM)]
    def mm(vec, qm, in_d, out_d, bias):
        sc, zp, raw = qm
        res = [float(bias[o]) for o in range(out_d)]
        for k in range(in_d):
            vk = vec[k] * sc
            if vk == 0.0: continue
            off = k * out_d
            for o in range(out_d):
                res[o] += vk * (raw[off + o] - zp)
        return res
    fv = [max(0.0, x) for x in mm(nf, q_ff, FEAT_DIM, FEAT_OUT, b_ff)]
    h = [max(0.0, x) for x in mm(tv + fv, q_hd0, EMB_DIM + FEAT_OUT, HIDDEN_DIM, b_hd0)]
    lg = mm(h, q_hd2, HIDDEN_DIM, NUM_CLASSES, b_hd2)
    mx = max(lg)
    e0, e1 = math.exp(lg[0] - mx), math.exp(lg[1] - mx)
    return e0 / (e0 + e1)

for test_q, tag in [
    ("tune to ESPN", "LOCAL"),
    ("what is the Broncos score", "LOCAL"),
    ("compare the Broncos offense across five playoffs and then set a reminder and trigger my lights webhook", "CLOUD"),
    ("summarize the main arguments from the last 20 minutes of this broadcast", "CLOUD"),
]:
    fs = extract_context_features(test_q, is_local_warm=True)
    p = infer_srt1(test_q, fs)
    print(f"  expected={tag:5s} p_local={p:.4f} -> {'LOCAL' if p >= DEFAULT_LOCAL_THRESHOLD else 'CLOUD'} | {test_q}")

print("\\n=== Hot-load onto Fire TV Stick (no APK rebuild needed!) ===")
print("adb -P 5038 push system1_router_int8.bin /data/local/tmp/system1_router_int8.bin")
print("adb -P 5038 shell \\"su -c 'UID=$(stat -c %u:%g /data/data/com.xtreamtv.launcher); mv /data/local/tmp/system1_router_int8.bin /data/data/com.xtreamtv.launcher/files/ai_llm/ && chown $UID /data/data/com.xtreamtv.launcher/files/ai_llm/system1_router_int8.bin && chmod 644 /data/data/com.xtreamtv.launcher/files/ai_llm/system1_router_int8.bin'\\"")
"""),
]

nb = {
    "nbformat": 4,
    "nbformat_minor": 5,
    "metadata": {
        "kernelspec": {"display_name": "Python 3", "language": "python", "name": "python3"},
        "language_info": {"name": "python", "version": "3.11"},
    },
    "cells": cells,
}

out = Path("/Users/kg/.gemini/antigravity/scratch/xtream-tv-launcher/training/train_system1_router_colab.ipynb")
out.write_text(json.dumps(nb, indent=2) + "\n", encoding="utf-8")
print(f"Wrote {out} ({len(cells)} cells)")

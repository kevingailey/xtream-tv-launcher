#!/usr/bin/env python3
"""
Zero-dependency exporter for Stage-7 commercial_highlight_multimodal_int8.onnx.
Parses the ONNX protobuf wire format directly and packs its quantized INT8 weights
and float32 biases/LayerNorm into a compact little-endian binary (`XMM1`) for fast,
zero-dependency Kotlin inference inside Xtream TV Launcher.
"""
from __future__ import annotations

import math
import re
import struct
import sys
from pathlib import Path

DEFAULT_ONNX = Path("/Users/kg/Downloads/commercial_multimodal_onnx/commercial_highlight_multimodal_int8.onnx")
DEFAULT_OUT = Path(__file__).resolve().parent.parent / "app/src/main/resources/ml/commercial_highlight_int8.bin"

CLASSES = ["PROGRAM", "COMMERCIAL", "STUDIO_BANTER", "BIG_PLAY_HIGHLIGHT"]
BUCKETS = 8192
MAX_LEN = 48
EMB_DIM = 24
AUDIO_DIM = 20
AUDIO_OUT = 16
VIS_DIM = 4
VIS_OUT = 8
HIDDEN_DIM = 48
NUM_CLASSES = 4


def read_varint(buf: bytes, i: int) -> tuple[int, int]:
    shift = 0
    val = 0
    while True:
        b = buf[i]
        i += 1
        val |= (b & 0x7F) << shift
        if not (b & 0x80):
            return val, i
        shift += 7


def parse_msg(buf: bytes) -> list[tuple[int, int, bytes | int]]:
    fields: list[tuple[int, int, bytes | int]] = []
    i = 0
    n = len(buf)
    while i < n:
        tag, i = read_varint(buf, i)
        fn = tag >> 3
        wt = tag & 7
        if wt == 0:
            v, i = read_varint(buf, i)
        elif wt == 1:
            v = buf[i : i + 8]
            i += 8
        elif wt == 2:
            ln, i = read_varint(buf, i)
            v = buf[i : i + ln]
            i += ln
        elif wt == 5:
            v = buf[i : i + 4]
            i += 4
        else:
            raise ValueError(f"Unsupported wire type {wt}")
        fields.append((fn, wt, v))
    return fields


def load_initializers(onnx_path: Path) -> dict[str, dict]:
    data = onnx_path.read_bytes()
    model = parse_msg(data)
    graph_bytes = [v for fn, _, v in model if fn == 7][0]
    graph = parse_msg(graph_bytes)  # type: ignore[arg-type]
    inits: dict[str, dict] = {}
    for fn, _, v in graph:
        if fn != 5:
            continue
        t = parse_msg(v)  # type: ignore[arg-type]
        name = [x.decode() for f, _, x in t if f == 8][0]  # type: ignore[union-attr]
        dt = [x for f, _, x in t if f == 2][0]
        dims: list[int] = []
        for f, wt, x in t:
            if f == 1:
                if wt == 0:
                    dims.append(int(x))  # type: ignore[arg-type]
                else:
                    j = 0
                    xb = x  # type: ignore[assignment]
                    while j < len(xb):
                        dv, j = read_varint(xb, j)
                        dims.append(dv)
        raw_list = [x for f, _, x in t if f == 9]
        raw = raw_list[0] if raw_list else b""
        fdat: list[float] = []
        for f, wt, x in t:
            if f == 4:
                if wt == 5:
                    fdat.append(struct.unpack("<f", x)[0])  # type: ignore[arg-type]
                elif wt == 2:
                    cnt = len(x) // 4  # type: ignore[arg-type]
                    fdat.extend(struct.unpack(f"<{cnt}f", x))  # type: ignore[arg-type]
        idat: list[int] = []
        for f, wt, x in t:
            if f == 5:
                if wt == 0:
                    idat.append(int(x))  # type: ignore[arg-type]
                elif wt == 2:
                    j = 0
                    xb = x  # type: ignore[assignment]
                    while j < len(xb):
                        iv, j = read_varint(xb, j)
                        idat.append(iv)
        inits[name] = {"dtype": dt, "dims": dims, "raw": raw, "fdat": fdat, "idat": idat}
    return inits


def get_floats(init: dict, expected: int) -> list[float]:
    if init["raw"]:
        cnt = len(init["raw"]) // 4
        vals = list(struct.unpack(f"<{cnt}f", init["raw"]))
    else:
        vals = list(init["fdat"])
    assert len(vals) == expected, f"Expected {expected} floats, got {len(vals)}"
    return vals


def get_scalar_float(init: dict) -> float:
    return get_floats(init, 1)[0]


def get_scalar_u8(init: dict) -> int:
    if init["raw"]:
        return int(init["raw"][0])
    if init["idat"]:
        return int(init["idat"][0]) & 0xFF
    raise ValueError(f"Cannot read scalar uint8 from {init}")


def export_bin(onnx_path: Path, out_path: Path) -> None:
    inits = load_initializers(onnx_path)
    an_w = get_floats(inits["an.weight"], AUDIO_DIM)
    an_b = get_floats(inits["an.bias"], AUDIO_DIM)

    q_specs = [
        ("emb.weight", BUCKETS * EMB_DIM, [BUCKETS, EMB_DIM]),
        ("af.weight_Transposed", AUDIO_DIM * AUDIO_OUT, [AUDIO_DIM, AUDIO_OUT]),
        ("vf.weight_Transposed", VIS_DIM * VIS_OUT, [VIS_DIM, VIS_OUT]),
        ("hd.0.weight_Transposed", HIDDEN_DIM * HIDDEN_DIM, [HIDDEN_DIM, HIDDEN_DIM]),
        ("hd.2.weight_Transposed", HIDDEN_DIM * NUM_CLASSES, [HIDDEN_DIM, NUM_CLASSES]),
    ]

    bias_specs = [
        ("af.bias", AUDIO_OUT),
        ("vf.bias", VIS_OUT),
        ("hd.0.bias", HIDDEN_DIM),
        ("hd.2.bias", NUM_CLASSES),
    ]

    out = bytearray()
    out.extend(b"XMM1")
    out.extend(struct.pack("<9i", 1, BUCKETS, EMB_DIM, AUDIO_DIM, AUDIO_OUT, VIS_DIM, VIS_OUT, HIDDEN_DIM, NUM_CLASSES))
    out.extend(struct.pack(f"<{AUDIO_DIM}f", *an_w))
    out.extend(struct.pack(f"<{AUDIO_DIM}f", *an_b))

    q_loaded = []
    for base, expected_len, expected_dims in q_specs:
        scale = get_scalar_float(inits[f"{base}_scale"])
        zp = get_scalar_u8(inits[f"{base}_zero_point"])
        q_init = inits[f"{base}_quantized"]
        assert q_init["dims"] == expected_dims, f"{base}: dims {q_init['dims']} != {expected_dims}"
        raw = q_init["raw"]
        assert len(raw) == expected_len, f"{base}: len {len(raw)} != {expected_len}"
        out.extend(struct.pack("<fB", scale, zp))
        out.extend(raw)
        q_loaded.append((scale, zp, raw))

    b_loaded = []
    for name, expected_len in bias_specs:
        bv = get_floats(inits[name], expected_len)
        out.extend(struct.pack(f"<{expected_len}f", *bv))
        b_loaded.append(bv)

    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_bytes(out)
    print(f"Exported {out_path} ({len(out)} bytes)")

    # Sanity forward pass using exact exported arrays (zeroed audio & visual, text-only)
    tok_re = re.compile(r"[a-z0-9']+")

    def fnv1a_1based(s: str) -> int:
        h = 2166136261
        for b in s.encode("utf-8"):
            h = ((h ^ b) * 16777619) & 0xFFFFFFFF
        return 1 + (h % (BUCKETS - 1))

    def matmul_q(vec: list[float], scale: float, zp: int, raw: bytes, in_d: int, out_d: int, bias: list[float]) -> list[float]:
        res = [bias[o] for o in range(out_d)]
        for k in range(in_d):
            vk = vec[k] * scale
            if vk == 0.0:
                continue
            off = k * out_d
            for o in range(out_d):
                res[o] += vk * (raw[off + o] - zp)
        return res

    def relu(v: list[float]) -> list[float]:
        return [x if x > 0.0 else 0.0 for x in v]

    def softmax(v: list[float]) -> list[float]:
        m = max(v)
        ex = [math.exp(x - m) for x in v]
        s = sum(ex)
        return [x / s for x in ex]

    def predict(text: str) -> list[float]:
        ws = tok_re.findall(text.lower())
        fs = ws + [f"{ws[j]}_{ws[j+1]}" for j in range(len(ws) - 1)]
        ids = [fnv1a_1based(x) for x in fs[:MAX_LEN]]
        es, ez, er = q_loaded[0]
        tv = [0.0] * EMB_DIM
        if ids:
            for tid in ids:
                off = tid * EMB_DIM
                for d in range(EMB_DIM):
                    tv[d] += (er[off + d] - ez) * es
            inv = 1.0 / len(ids)
            tv = [x * inv for x in tv]
        # LayerNorm on zero audio -> beta (bias)
        an_zero = list(an_b)
        av = relu(matmul_q(an_zero, q_loaded[1][0], q_loaded[1][1], q_loaded[1][2], AUDIO_DIM, AUDIO_OUT, b_loaded[0]))
        vv = relu(matmul_q([0.0] * VIS_DIM, q_loaded[2][0], q_loaded[2][1], q_loaded[2][2], VIS_DIM, VIS_OUT, b_loaded[1]))
        cat = tv + av + vv
        h = relu(matmul_q(cat, q_loaded[3][0], q_loaded[3][1], q_loaded[3][2], HIDDEN_DIM, HIDDEN_DIM, b_loaded[2]))
        logits = matmul_q(h, q_loaded[4][0], q_loaded[4][1], q_loaded[4][2], HIDDEN_DIM, NUM_CLASSES, b_loaded[3])
        return softmax(logits)

    samples = [
        ("PROGRAM", "lining up in shotgun formation on second down"),
        ("COMMERCIAL", "ask your doctor if this prescription is right for you"),
        ("STUDIO_BANTER", "we will be right back after these brief messages"),
        ("BIG_PLAY_HIGHLIGHT", "touchdown unbelievable catch in the end zone"),
    ]
    print("fnv1a_1based('touchdown') =", fnv1a_1based("touchdown"))
    for expected_cls, phrase in samples:
        probs = predict(phrase)
        top_i = max(range(len(probs)), key=lambda idx: probs[idx])
        print(f"  expected={expected_cls:18s} pred={CLASSES[top_i]:18s} probs={[round(p, 4) for p in probs]}")


if __name__ == "__main__":
    onnx_in = Path(sys.argv[1]) if len(sys.argv) > 1 else DEFAULT_ONNX
    bin_out = Path(sys.argv[2]) if len(sys.argv) > 2 else DEFAULT_OUT
    export_bin(onnx_in, bin_out)

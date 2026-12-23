#!/usr/bin/env python3
"""Evaluate client-side resize/JPEG compression profiles for OCR & JP KIE parity.

Reports aggregate byte reduction, OCR latency, CER, and field accuracy only.
Never prints or writes receipt text, merchant names, amounts, or sample contents.
"""

from __future__ import annotations

import argparse
import base64
import io
import json
import os
import statistics
import sys
import time
import urllib.request
from dataclasses import dataclass
from pathlib import Path
from typing import Any

from PIL import Image, ImageOps

SCRIPT_DIR = Path(__file__).resolve().parent
OCR_SERVICE_ROOT = SCRIPT_DIR.parent
if str(OCR_SERVICE_ROOT) not in sys.path:
    sys.path.insert(0, str(OCR_SERVICE_ROOT))

from app.metrics import compute_cer, compute_field_accuracy
from app.ocr_engine import create_ocr_engine
from app.pipeline import DocumentPipeline
from app.schemas import ProcessRequest


@dataclass(frozen=True)
class ResizeProfile:
    name: str
    max_edge_px: int | None
    jpeg_quality: int | None


DEFAULT_PROFILES: tuple[ResizeProfile, ...] = (
    ResizeProfile(name="original", max_edge_px=None, jpeg_quality=None),
    ResizeProfile(name="edge2048_q85", max_edge_px=2048, jpeg_quality=85),
    ResizeProfile(name="edge2048_q80", max_edge_px=2048, jpeg_quality=80),
    ResizeProfile(name="edge1600_q85", max_edge_px=1600, jpeg_quality=85),
)

EVAL_FIELDS = ("merchant_name", "transaction_date", "total_amount", "currency")


def apply_profile(raw_bytes: bytes, profile: ResizeProfile) -> bytes:
    """Apply client-equivalent EXIF auto-orient, optional downscale, and JPEG re-encode."""
    if profile.max_edge_px is None or profile.jpeg_quality is None:
        return raw_bytes

    with Image.open(io.BytesIO(raw_bytes)) as img:
        oriented = ImageOps.exif_transpose(img)
        if oriented.mode in ("RGBA", "LA", "P"):
            bg = Image.new("RGB", oriented.size, (255, 255, 255))
            rgba = oriented.convert("RGBA")
            bg.paste(rgba, mask=rgba.split()[-1])
            rgb = bg
        else:
            rgb = oriented.convert("RGB")

        w, h = rgb.size
        scale = min(1.0, profile.max_edge_px / max(w, h))
        if scale < 1.0:
            new_size = (max(1, round(w * scale)), max(1, round(h * scale)))
            rgb = rgb.resize(new_size, Image.Resampling.LANCZOS)

        buf = io.BytesIO()
        rgb.save(buf, format="JPEG", quality=profile.jpeg_quality)
        candidate = buf.getvalue()
        return candidate if len(candidate) < int(len(raw_bytes) * 0.95) else raw_bytes


def percentile(values: list[float], pct: float) -> float:
    if not values:
        return 0.0
    ordered = sorted(values)
    idx = min(len(ordered) - 1, max(0, int(round((len(ordered) - 1) * pct))))
    return ordered[idx]


def select_samples(dataset_dir: Path, limit: int | None) -> list[tuple[Path, Path]]:
    pairs: list[tuple[Path, Path]] = []
    for gt_file in sorted(dataset_dir.glob("*.json")):
        for ext in (".jpg", ".jpeg", ".png", ".webp"):
            img = gt_file.with_suffix(ext)
            if img.exists():
                pairs.append((gt_file, img))
                break
    if limit is None or limit <= 0 or limit >= len(pairs):
        return pairs
    step = len(pairs) / limit
    return [pairs[int(i * step)] for i in range(limit)]


def call_remote_ocr(ocr_url: str, payload: dict[str, Any], timeout_s: float = 60.0) -> dict[str, Any]:
    body = json.dumps(payload).encode("utf-8")
    req = urllib.request.Request(
        ocr_url,
        data=body,
        headers={"Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=timeout_s) as resp:
        return json.loads(resp.read().decode("utf-8"))


def evaluate_profile(
    pipeline: DocumentPipeline | None,
    ocr_url: str | None,
    samples: list[tuple[Path, Path]],
    profile: ResizeProfile,
) -> dict[str, Any]:
    raw_sizes: list[int] = []
    out_sizes: list[int] = []
    resize_ms: list[float] = []
    ocr_ms: list[float] = []
    cers: list[float] = []
    exact_matches: list[float] = []
    field_hits = {f: 0 for f in EVAL_FIELDS}
    field_totals = {f: 0 for f in EVAL_FIELDS}

    for gt_path, img_path in samples:
        gt_data = json.loads(gt_path.read_text(encoding="utf-8"))
        raw_bytes = img_path.read_bytes()
        raw_sizes.append(len(raw_bytes))

        t0 = time.perf_counter()
        encoded = apply_profile(raw_bytes, profile)
        resize_ms.append((time.perf_counter() - t0) * 1000.0)
        out_sizes.append(len(encoded))

        payload = {
            "imageBase64": base64.b64encode(encoded).decode("ascii"),
            "profile": "jp-receipt-v1",
            "engine": "ppocr",
            "pageNumber": 1,
            "mimeType": "image/jpeg",
        }
        t1 = time.perf_counter()
        if ocr_url:
            raw_resp = call_remote_ocr(ocr_url, payload)
            ocr_ms.append((time.perf_counter() - t1) * 1000.0)
            fields = raw_resp.get("fields") or {}
            total_entry = fields.get("totalAmount") or {}
            total_val = total_entry.get("value") if isinstance(total_entry, dict) else None
            merchant_val = (fields.get("merchantName") or {}).get("value") if isinstance(fields.get("merchantName"), dict) else None
            date_val = (fields.get("transactionDate") or {}).get("value") if isinstance(fields.get("transactionDate"), dict) else None
            currency_val = (fields.get("currency") or {}).get("value") if isinstance(fields.get("currency"), dict) else None
            raw_text = str(raw_resp.get("rawText") or "")
        else:
            assert pipeline is not None
            resp = pipeline.process(ProcessRequest(**payload))
            ocr_ms.append((time.perf_counter() - t1) * 1000.0)
            fields = getattr(resp, "fields", {}) or {}
            total_val = fields.get("totalAmount").value if fields.get("totalAmount") else None
            merchant_val = fields.get("merchantName").value if fields.get("merchantName") else None
            date_val = fields.get("transactionDate").value if fields.get("transactionDate") else None
            currency_val = fields.get("currency").value if fields.get("currency") else None
            raw_text = getattr(resp, "rawText", "") or ""

        try:
            total_num = float(total_val) if total_val is not None else None
        except (TypeError, ValueError):
            total_num = None

        pred_data = {
            "merchant_name": merchant_val,
            "transaction_date": date_val,
            "total_amount": total_num,
            "currency": currency_val,
            "raw_text": raw_text,
        }

        acc = compute_field_accuracy(gt_data, pred_data, fields=list(EVAL_FIELDS))
        exact_matches.append(acc["exact_match_ratio"])
        for f in EVAL_FIELDS:
            if gt_data.get(f) is not None:
                field_totals[f] += 1
                if acc["field_details"].get(f) is True:
                    field_hits[f] += 1

        ref_text = gt_data.get("raw_text", "")
        if ref_text:
            cers.append(compute_cer(ref_text, pred_data["raw_text"]))

    total_raw = sum(raw_sizes) or 1
    total_out = sum(out_sizes)
    return {
        "profile": profile.name,
        "samples": len(samples),
        "bytes_raw_total": total_raw,
        "bytes_out_total": total_out,
        "byte_reduction_pct": round((1.0 - total_out / total_raw) * 100.0, 2),
        "bytes_p50": round(percentile([float(x) for x in out_sizes], 0.50)),
        "bytes_p95": round(percentile([float(x) for x in out_sizes], 0.95)),
        "resize_p50_ms": round(percentile(resize_ms, 0.50), 1),
        "ocr_p50_ms": round(percentile(ocr_ms, 0.50), 1),
        "ocr_p95_ms": round(percentile(ocr_ms, 0.95), 1),
        "mean_cer_pct": round(statistics.mean(cers) * 100.0, 2) if cers else 0.0,
        "mean_exact_match_pct": round(statistics.mean(exact_matches) * 100.0, 2) if exact_matches else 0.0,
        "field_accuracy_pct": {
            f: round((field_hits[f] / field_totals[f]) * 100.0, 2) if field_totals[f] else 0.0
            for f in EVAL_FIELDS
        },
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--dataset", required=True, type=Path, help="Path to benchmark dataset dir")
    parser.add_argument("--limit", type=int, default=40, help="Stratified sample count (0 = all)")
    parser.add_argument("--ocr-url", type=str, default=None, help="Optional remote POST /process URL (skips local paddleocr)")
    parser.add_argument("--output-json", type=Path, default=None, help="Optional JSON report path")
    args = parser.parse_args()

    os.environ.setdefault("PADDLEOCR_DEVICE", "cpu")
    os.environ.setdefault("RECEIPT_OCR_PROCESSING_MODE", "jp-local")

    samples = select_samples(args.dataset, None if args.limit == 0 else args.limit)
    if not samples:
        raise SystemExit(f"No image/json sample pairs found in {args.dataset}")

    pipeline: DocumentPipeline | None = None
    if not args.ocr_url:
        engine = create_ocr_engine(prefer_local_dirs=True)
        pipeline = DocumentPipeline(ocr_engine=engine, artifact_dir=OCR_SERVICE_ROOT / "artifacts" / "jp-kie-v1")

    results = [evaluate_profile(pipeline, args.ocr_url, samples, p) for p in DEFAULT_PROFILES]
    print("| Profile | Samples | Out p50 (KB) | Out p95 (KB) | Size Saved | OCR p50 (ms) | OCR p95 (ms) | CER | Exact | Merchant | Date | Total | Currency |")
    print("| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |")
    for r in results:
        fa = r["field_accuracy_pct"]
        print(
            f"| {r['profile']} | {r['samples']} | {r['bytes_p50']/1024:.0f} | {r['bytes_p95']/1024:.0f} | "
            f"{r['byte_reduction_pct']:.1f}% | {r['ocr_p50_ms']:.0f} | {r['ocr_p95_ms']:.0f} | "
            f"{r['mean_cer_pct']:.2f}% | {r['mean_exact_match_pct']:.2f}% | "
            f"{fa['merchant_name']:.1f}% | {fa['transaction_date']:.1f}% | {fa['total_amount']:.1f}% | {fa['currency']:.1f}% |"
        )

    if args.output_json:
        args.output_json.parent.mkdir(parents=True, exist_ok=True)
        args.output_json.write_text(json.dumps(results, indent=2), encoding="utf-8")


if __name__ == "__main__":
    main()

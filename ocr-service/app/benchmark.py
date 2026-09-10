"""Benchmark runner evaluating OCR/VLM engines against sample ground truth datasets."""

import argparse
import json
import logging
import os
import sys
import time
from pathlib import Path
from typing import Any, Dict, List

from app.metrics import compute_cer, compute_field_accuracy, compute_total_discrepancy

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)


def _get_adapter(engine: str):
    try:
        if engine == "ppocr":
            from app.adapters.ppocr_adapter import PpocrAdapter
            return PpocrAdapter()
        elif engine == "paddleocr_vl":
            from app.adapters.paddleocr_vl_adapter import PaddleOcrVlAdapter
            return PaddleOcrVlAdapter()
        elif engine in ("gemini_vlm", "gemini"):
            from app.adapters.gemini_vlm_adapter import GeminiVlmAdapter
            return GeminiVlmAdapter(
                api_key=os.getenv("RECEIPT_OCR_GEMINI_API_KEY"),
                model_name=os.getenv("RECEIPT_OCR_MODEL_NAME", "gemini-2.5-flash"),
            )
    except Exception as e:
        logger.warning(f"Failed to initialize adapter {engine}: {e}")
    return None


def run_benchmark(
    dataset_dir: str,
    engine: str = "ppocr",
) -> Dict[str, Any]:
    """Execute evaluation benchmark across annotated receipts in dataset_dir.

    Step 1: Discover all ground truth JSON files and corresponding receipt images.
    Step 2: Measure latency and run inference per sample.
    Step 3: Aggregate exact match accuracy, CER, discrepancy, and p50/p95 latency.
    """
    dataset_path = Path(dataset_dir)
    if not dataset_path.exists() or not dataset_path.is_dir():
        logger.warning(f"Dataset path {dataset_dir} does not exist. No benchmark results.")
        return {
            "total_samples": 0,
            "engine": engine,
            "mean_exact_match": 0.0,
            "mean_cer": 0.0,
            "latency_p50_ms": 0.0,
            "latency_p95_ms": 0.0,
            "status": "DATASET_NOT_FOUND",
        }

    json_files = sorted(dataset_path.glob("*.json"))
    if not json_files:
        logger.info(f"No JSON files found in {dataset_dir}.")
        return {
            "total_samples": 0,
            "engine": engine,
            "mean_exact_match": 0.0,
            "mean_cer": 0.0,
            "latency_p50_ms": 0.0,
            "latency_p95_ms": 0.0,
            "status": "NO_SAMPLES",
        }

    adapter = _get_adapter(engine)
    exact_matches: List[float] = []
    cers: List[float] = []
    latencies_ms: List[float] = []

    for gt_file in json_files:
        try:
            with open(gt_file, "r", encoding="utf-8") as f:
                gt_data = json.load(f)
        except Exception as e:
            logger.error(f"Failed to read {gt_file}: {e}")
            continue

        image_file = None
        for ext in [".jpg", ".jpeg", ".png", ".webp"]:
            candidate = gt_file.with_suffix(ext)
            if candidate.exists():
                image_file = candidate
                break

        pred_data = {}
        start_time = time.perf_counter()
        if image_file and adapter:
            try:
                with open(image_file, "rb") as img_f:
                    img_bytes = img_f.read()
                result = adapter.extract(img_bytes)
                pred_data = {
                    "merchant_name": result.merchant_name,
                    "transaction_date": result.transaction_date,
                    "total_amount": float(result.total_amount) if result.total_amount else None,
                    "currency": result.currency,
                    "raw_text": result.raw_text or "",
                }
            except Exception as e:
                logger.warning(f"Inference failed for {image_file.name}: {e}")
        else:
            logger.warning(f"No corresponding image found or adapter unavailable for {gt_file.name}")
        duration_ms = (time.perf_counter() - start_time) * 1000

        acc = compute_field_accuracy(gt_data, pred_data)
        exact_matches.append(acc["exact_match_ratio"])
        latencies_ms.append(duration_ms)

        ref_text = gt_data.get("raw_text", "")
        pred_text = pred_data.get("raw_text", "")
        if ref_text:
            cers.append(compute_cer(ref_text, pred_text))

    count = len(exact_matches)
    latencies_ms.sort()
    p50_idx = int(count * 0.5) if count > 0 else 0
    p95_idx = min(int(count * 0.95), count - 1) if count > 0 else 0

    return {
        "total_samples": count,
        "engine": engine,
        "mean_exact_match": sum(exact_matches) / count if count > 0 else 0.0,
        "mean_cer": sum(cers) / len(cers) if cers else 0.0,
        "latency_p50_ms": latencies_ms[p50_idx] if latencies_ms else 0.0,
        "latency_p95_ms": latencies_ms[p95_idx] if latencies_ms else 0.0,
    }


def main():
    parser = argparse.ArgumentParser(description="Run Document Understanding Evaluation Benchmark")
    parser.add_argument("--dataset", required=True, help="Directory containing annotated sample receipts")
    parser.add_argument(
        "--engine",
        choices=["ppocr", "paddleocr_vl", "gemini_vlm", "gemini"],
        default="ppocr",
        help="OCR / VLM engine to benchmark",
    )
    args = parser.parse_args()

    results = run_benchmark(args.dataset, args.engine)
    print(json.dumps(results, indent=2))


if __name__ == "__main__":
    main()

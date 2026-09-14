"""Benchmark runner evaluating OCR/VLM engines against sample ground truth datasets."""

import argparse
import json
import logging
import os
import sys
import time
from pathlib import Path
from typing import Any, Dict, List

from app.metrics import (
    ExtractionErrorType,
    classify_extraction_error,
    compute_cer,
    compute_field_accuracy,
    compute_total_discrepancy,
)

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)


def _get_adapter(engine: str):
    try:
        if engine == "ppocr":
            from app.adapters.ppocr_adapter import PpocrAdapter
            from app.ocr_engine import create_ocr_engine
            try:
                ocr_engine = create_ocr_engine(prefer_local_dirs=True)
                return PpocrAdapter(paddle_ocr_engine=ocr_engine)
            except Exception as ex:
                logger.warning(f"Could not initialize paddleocr engine for adapter: {ex}")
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
    adapter: Any = None,
) -> Dict[str, Any]:
    """Execute evaluation benchmark across annotated receipts in dataset_dir.

    Step 1: Discover all ground truth JSON files and corresponding receipt images.
    Step 2: Track attempted, succeeded, failed, and skipped samples.
    Step 3: Measure latency strictly on succeeded samples.
    Step 4: Aggregate exact match accuracy, CER, discrepancy, and p50/p95 latency.
    """
    dataset_path = Path(dataset_dir)
    if not dataset_path.exists() or not dataset_path.is_dir():
        logger.warning(f"Dataset path {dataset_dir} does not exist. No benchmark results.")
        return {
            "total_samples": 0,
            "attempted_samples": 0,
            "succeeded_samples": 0,
            "failed_samples": 0,
            "skipped_samples": 0,
            "engine": engine,
            "mean_exact_match": 0.0,
            "mean_cer": 0.0,
            "latency_p50_ms": 0.0,
            "latency_p95_ms": 0.0,
            "mean_latency_ms": 0.0,
            "status": "DATASET_NOT_FOUND",
        }

    json_files = sorted(dataset_path.glob("*.json"))
    if not json_files:
        logger.info(f"No JSON files found in {dataset_dir}.")
        return {
            "total_samples": 0,
            "attempted_samples": 0,
            "succeeded_samples": 0,
            "failed_samples": 0,
            "skipped_samples": 0,
            "engine": engine,
            "mean_exact_match": 0.0,
            "mean_cer": 0.0,
            "latency_p50_ms": 0.0,
            "latency_p95_ms": 0.0,
            "mean_latency_ms": 0.0,
            "status": "NO_SAMPLES",
        }

    if adapter is None:
        adapter = _get_adapter(engine)

    attempted_samples = 0
    succeeded_samples = 0
    failed_samples = 0
    skipped_samples = 0

    exact_matches: List[float] = []
    cers: List[float] = []
    latencies_ms: List[float] = []
    field_counts: Dict[str, int] = {}
    field_matched: Dict[str, int] = {}
    field_error_counts: Dict[str, Dict[str, int]] = {
        f: {} for f in ["merchant_name", "transaction_date", "total_amount", "currency"]
    }

    for gt_file in json_files:
        try:
            with open(gt_file, "r", encoding="utf-8") as f:
                gt_data = json.load(f)
        except Exception as e:
            logger.error(f"Failed to read {gt_file}: {e}")
            skipped_samples += 1
            continue

        image_file = None
        for ext in [".jpg", ".jpeg", ".png", ".webp"]:
            candidate = gt_file.with_suffix(ext)
            if candidate.exists():
                image_file = candidate
                break

        if not image_file or not adapter:
            logger.warning(f"Skipping {gt_file.name}: image file or adapter unavailable")
            skipped_samples += 1
            continue

        if hasattr(adapter, "is_available") and not adapter.is_available:
            logger.warning(f"Skipping {gt_file.name}: adapter {engine} is not available")
            skipped_samples += 1
            continue

        inference_succeeded = False
        pred_data = {}
        start_time = time.perf_counter()
        try:
            with open(image_file, "rb") as img_f:
                img_bytes = img_f.read()
            result = adapter.extract(img_bytes)
            duration_ms = (time.perf_counter() - start_time) * 1000

            # Step 3b: Classify result based on explicit status and warnings
            result_status = getattr(result, "status", "SUCCEEDED")
            is_unavailable = result_status == "UNAVAILABLE" or any(
                "UNAVAILABLE" in (w or "").upper() or "NOT LOADED" in (w or "").upper()
                for w in (result.warnings or [])
            )
            if is_unavailable:
                skipped_samples += 1
                logger.warning(f"Engine unavailable for {image_file.name}: {result.warnings}")
                continue

            # Engine was available and attempted inference
            attempted_samples += 1

            is_failed = result_status == "FAILED" or any(
                "OCR ENGINE ERROR" in (w or "").upper() or "ERROR:" in (w or "").upper()
                for w in (result.warnings or [])
            )
            if is_failed:
                failed_samples += 1
                exact_matches.append(0.0)
                logger.warning(f"Engine failed for {image_file.name}: {result.error_message or result.warnings}")
                # Count towards denominator for present fields, attributing failure error
                for f_name in ["merchant_name", "transaction_date", "total_amount", "currency"]:
                    if gt_data.get(f_name) is not None:
                        field_counts[f_name] = field_counts.get(f_name, 0) + 1
                        field_error_counts[f_name][ExtractionErrorType.ENGINE_FAILURE.value] = (
                            field_error_counts[f_name].get(ExtractionErrorType.ENGINE_FAILURE.value, 0) + 1
                        )
                continue

            pred_data = {
                "merchant_name": result.merchant_name,
                "transaction_date": result.transaction_date,
                "total_amount": float(result.total_amount) if result.total_amount else None,
                "currency": result.currency,
                "raw_text": result.raw_text or "",
            }
            inference_succeeded = True
            succeeded_samples += 1
            latencies_ms.append(duration_ms)
        except Exception as e:
            attempted_samples += 1
            failed_samples += 1
            exact_matches.append(0.0)
            logger.warning(f"Inference threw exception for {image_file.name}: {e}")
            # Count towards denominator for present fields, attributing exception
            for f_name in ["merchant_name", "transaction_date", "total_amount", "currency"]:
                if gt_data.get(f_name) is not None:
                    field_counts[f_name] = field_counts.get(f_name, 0) + 1
                    field_error_counts[f_name][ExtractionErrorType.ENGINE_FAILURE.value] = (
                        field_error_counts[f_name].get(ExtractionErrorType.ENGINE_FAILURE.value, 0) + 1
                    )
            continue

        if inference_succeeded:
            eval_fields = [k for k in ["merchant_name", "transaction_date", "total_amount", "currency"] if k in gt_data]
            if not eval_fields:
                eval_fields = [k for k in gt_data.keys() if k != "raw_text"]
            acc = compute_field_accuracy(gt_data, pred_data, fields=eval_fields if eval_fields else None)
            exact_matches.append(acc["exact_match_ratio"])

            ref_text = gt_data.get("raw_text", "")
            pred_text = pred_data.get("raw_text", "")
            if ref_text:
                cers.append(compute_cer(ref_text, pred_text))

            for f_name in ["merchant_name", "transaction_date", "total_amount", "currency"]:
                if f_name in gt_data and gt_data[f_name] is not None:
                    field_counts[f_name] = field_counts.get(f_name, 0) + 1
                    # Use domain-specific accuracy from compute_field_accuracy
                    if acc["field_details"].get(f_name) is True:
                        field_matched[f_name] = field_matched.get(f_name, 0) + 1
                    else:
                        err_type = classify_extraction_error(
                            field_name=f_name,
                            gt_val=gt_data.get(f_name),
                            pred_val=pred_data.get(f_name),
                            raw_ocr_text=pred_text,
                        )
                        err_key = err_type.value if err_type else "MISMATCH"
                        field_error_counts[f_name][err_key] = field_error_counts[f_name].get(err_key, 0) + 1

    total_count = len(json_files)
    latencies_ms.sort()
    succ_count = len(latencies_ms)
    p50_idx = int(succ_count * 0.5) if succ_count > 0 else 0
    p95_idx = min(int(succ_count * 0.95), succ_count - 1) if succ_count > 0 else 0

    field_accuracy = {
        f_name: round(field_matched.get(f_name, 0) / field_counts[f_name], 4)
        if field_counts.get(f_name, 0) > 0 else 0.0
        for f_name in ["merchant_name", "transaction_date", "total_amount", "currency"]
    }

    return {
        "total_samples": total_count,
        "attempted_samples": attempted_samples,
        "succeeded_samples": succeeded_samples,
        "failed_samples": failed_samples,
        "skipped_samples": skipped_samples,
        "engine": engine,
        "mean_exact_match": sum(exact_matches) / len(exact_matches) if exact_matches else 0.0,
        "mean_cer": sum(cers) / len(cers) if cers else 0.0,
        "field_accuracy": field_accuracy,
        "field_counts": field_counts,
        "error_breakdown": field_error_counts,
        "latency_p50_ms": latencies_ms[p50_idx] if succ_count > 0 else 0.0,
        "latency_p95_ms": latencies_ms[p95_idx] if succ_count > 0 else 0.0,
        "mean_latency_ms": sum(latencies_ms) / succ_count if succ_count > 0 else 0.0,
        "status": (
            "COMPLETED" if succeeded_samples > 0
            else ("ENGINE_UNAVAILABLE" if skipped_samples > 0 and attempted_samples == 0
            else ("ALL_FAILED" if attempted_samples > 0
            else "NO_SAMPLES"))
        ),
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

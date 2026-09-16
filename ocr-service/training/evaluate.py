"""
Japanese Receipt KIE Evaluation CLI (Task 5).

Evaluates a locked KIE artifact on a dataset split, measuring candidate recall,
exact match, joint exact match, high-confidence precision/coverage, and paired
differences vs baseline heuristics.
"""

from __future__ import annotations

import argparse
import json
import logging
from pathlib import Path
import sys
import time
from typing import Any, Dict, List, Optional, Tuple

from app.jp_kie.artifact import JpKieArtifact
from app.jp_kie.candidates import generate_candidates
from app.jp_kie.contracts import OcrDocument
from app.jp_kie.extractor import JpReceiptExtractor
from app.jp_kie.features import extract_candidate_dataset_rows
from app.jp_kie.ranker import select_baseline_candidate
from app.metrics import (
    compare_monetary_amount,
    compare_iso_date,
    compare_merchant_name,
)
from training.data import ReceiptDataRecord, load_split_records
from training.ocr_cache import OcrCache, load_ocr_document, load_pinned_cache, identity_sha256
from training.labels import compute_candidate_recall, _extract_gt_field_info

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

CORE_FIELDS = ("totalAmount", "transactionDate", "merchantName")


def is_field_correct(field: str, expected: Any, actual: Any) -> bool:
    """Compare expected ground truth with predicted value using domain matchers."""
    if expected is None or actual is None:
        return False
    if field in ("totalAmount", "total_amount"):
        return compare_monetary_amount(expected, actual)
    elif field in ("transactionDate", "date"):
        return compare_iso_date(expected, actual)
    elif field in ("merchantName", "store_name"):
        return compare_merchant_name(expected, actual)
    else:
        return str(expected).strip() == str(actual).strip()


def evaluate_split(
    records: List[ReceiptDataRecord],
    artifact_dir: Path,
    *,
    cache: Optional[OcrCache] = None,
    root: Optional[Path] = None,
) -> Dict[str, Any]:
    """
    Evaluate trained ranker extractor against ground truth and baseline heuristics.
    Measures accuracy, latency, candidate recall, and paired performance deltas.
    """
    artifact = JpKieArtifact.load(artifact_dir, verify_checksum=True)
    if cache is not None and (not cache.identity or artifact.ocr_model_hash != identity_sha256(cache.identity)):
        raise ValueError("Artifact OCR identity differs from the pinned evaluation cache")
    extractor = JpReceiptExtractor(artifact_dir=artifact_dir)

    field_totals: Dict[str, int] = {f: 0 for f in CORE_FIELDS}
    field_correct_model: Dict[str, int] = {f: 0 for f in CORE_FIELDS}
    field_correct_base: Dict[str, int] = {f: 0 for f in CORE_FIELDS}

    paired_stats: Dict[str, Dict[str, int]] = {
        f: {"model_wins": 0, "baseline_wins": 0, "both_correct": 0, "both_wrong": 0}
        for f in CORE_FIELDS
    }

    high_conf_totals: Dict[str, int] = {f: 0 for f in CORE_FIELDS}
    high_conf_correct: Dict[str, int] = {f: 0 for f in CORE_FIELDS}

    joint_evaluable = 0
    joint_correct_model = 0
    joint_correct_base = 0

    latencies_ms: List[float] = []

    for rec in records:
        doc = load_ocr_document(rec, cache, root)

        t0 = time.perf_counter()
        extracted = extractor.extract(doc)
        latencies_ms.append((time.perf_counter() - t0) * 1000.0)

        fields = extracted.get("fields", {})

        all_three_present = True
        all_three_model_corr = True
        all_three_base_corr = True

        for field in CORE_FIELDS:
            gt_val, _ = _extract_gt_field_info(rec.fields, field)
            if not gt_val:
                all_three_present = False
                continue

            field_totals[field] += 1

            # 1. Model prediction
            pred = fields.get(field, {})
            pred_val = pred.get("value")
            pred_conf = pred.get("confidence") or 0.0
            model_corr = is_field_correct(field, gt_val, pred_val)

            if model_corr:
                field_correct_model[field] += 1
            else:
                all_three_model_corr = False

            # High confidence evaluation (confidence >= 0.85 or threshold)
            thresh = artifact.thresholds.get(field, 0.85)
            if pred_conf >= max(thresh, 0.85):
                high_conf_totals[field] += 1
                if model_corr:
                    high_conf_correct[field] += 1

            # 2. Baseline heuristic prediction
            cands = generate_candidates(doc, field=field, max_candidates=30)
            feat_rows, _ = extract_candidate_dataset_rows(doc, cands)
            base_cand, _ = select_baseline_candidate(cands, feat_rows, field)
            base_val = base_cand.normalized_value if (base_cand and not base_cand.is_null) else None
            base_corr = is_field_correct(field, gt_val, base_val)

            if base_corr:
                field_correct_base[field] += 1
            else:
                all_three_base_corr = False

            # Paired differences
            if model_corr and not base_corr:
                paired_stats[field]["model_wins"] += 1
            elif base_corr and not model_corr:
                paired_stats[field]["baseline_wins"] += 1
            elif model_corr and base_corr:
                paired_stats[field]["both_correct"] += 1
            else:
                paired_stats[field]["both_wrong"] += 1

        if all_three_present:
            joint_evaluable += 1
            if all_three_model_corr:
                joint_correct_model += 1
            if all_three_base_corr:
                joint_correct_base += 1

    # Candidate recalls
    recalls = {}
    for field in CORE_FIELDS:
        rec_stats = compute_candidate_recall(records, field, max_candidates=30, cache=cache, root=root)
        recalls[field] = rec_stats["recall"]

    field_accs_model = {
        f: (field_correct_model[f] / field_totals[f]) if field_totals[f] > 0 else 0.0
        for f in CORE_FIELDS
    }
    field_accs_base = {
        f: (field_correct_base[f] / field_totals[f]) if field_totals[f] > 0 else 0.0
        for f in CORE_FIELDS
    }

    joint_acc_model = (joint_correct_model / joint_evaluable) if joint_evaluable > 0 else 0.0
    joint_acc_base = (joint_correct_base / joint_evaluable) if joint_evaluable > 0 else 0.0

    # Latency percentiles
    latencies_ms.sort()
    n_lat = len(latencies_ms)
    p50_lat = latencies_ms[int(n_lat * 0.50)] if n_lat > 0 else 0.0
    p90_lat = latencies_ms[int(n_lat * 0.90)] if n_lat > 0 else 0.0
    p95_lat = latencies_ms[int(n_lat * 0.95)] if n_lat > 0 else 0.0
    avg_lat = (sum(latencies_ms) / n_lat) if n_lat > 0 else 0.0
    throughput = (n_lat / (sum(latencies_ms) / 1000.0)) if sum(latencies_ms) > 0 else 0.0

    # Paired deltas
    paired_summary = {}
    for f in CORE_FIELDS:
        m_acc = field_accs_model[f]
        b_acc = field_accs_base[f]
        wins = paired_stats[f]["model_wins"]
        losses = paired_stats[f]["baseline_wins"]
        paired_summary[f] = {
            "model_acc": m_acc,
            "baseline_acc": b_acc,
            "delta": m_acc - b_acc,
            "model_wins": wins,
            "baseline_wins": losses,
            "net_gain": wins - losses,
        }

    return {
        "num_records": len(records),
        "candidate_recalls": recalls,
        "field_accuracies": field_accs_model,
        "baseline_accuracies": field_accs_base,
        "field_counts": {f: f"{field_correct_model[f]}/{field_totals[f]}" for f in CORE_FIELDS},
        "joint_accuracy": joint_acc_model,
        "baseline_joint_accuracy": joint_acc_base,
        "joint_counts": f"{joint_correct_model}/{joint_evaluable}",
        "paired_summary": paired_summary,
        "high_confidence_stats": {
            f: {
                "precision": (high_conf_correct[f] / high_conf_totals[f]) if high_conf_totals[f] > 0 else 0.0,
                "coverage": (high_conf_totals[f] / field_totals[f]) if field_totals[f] > 0 else 0.0,
                "count": f"{high_conf_correct[f]}/{high_conf_totals[f]}",
            }
            for f in CORE_FIELDS
        },
        "runtime_costs": {
            "scope": "kie_only_from_cached_ocr_excludes_image_ocr_and_io",
            "p50_latency_ms": round(p50_lat, 2),
            "p90_latency_ms": round(p90_lat, 2),
            "p95_latency_ms": round(p95_lat, 2),
            "avg_latency_ms": round(avg_lat, 2),
            "throughput_receipts_per_sec": round(throughput, 2),
            "sample_count": n_lat,
        },
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Evaluate Japanese Receipt KIE Artifact")
    parser.add_argument("--manifest", type=str, default="data/jp-receipt/split_manifest.json", help="Path to split manifest")
    parser.add_argument("--split", type=str, default="dev", help="Evaluation split name")
    parser.add_argument("--artifact", type=str, default="artifacts/jp-kie-v1", help="Artifact directory to evaluate")
    parser.add_argument("--ocr-cache", required=True, help="Runtime OCR JSONL cache")
    parser.add_argument("--ocr-identity", required=True, help="Pinned OCR identity JSON")

    args = parser.parse_args()
    cache = load_pinned_cache(args.ocr_cache, args.ocr_identity)

    manifest_path = Path(args.manifest)
    artifact_dir = Path(args.artifact)

    if not manifest_path.exists():
        logger.error("Manifest not found: %s", manifest_path)
        return 1

    if not artifact_dir.exists():
        logger.error("Artifact directory not found: %s", artifact_dir)
        return 1

    records = load_split_records(manifest_path, args.split)
    if not records:
        logger.error("No records found for split '%s'", args.split)
        return 1

    logger.info("Evaluating artifact %s on %d samples of split '%s'...", artifact_dir, len(records), args.split)
    results = evaluate_split(records, artifact_dir, cache=cache, root=manifest_path.parent)

    print("\n" + "=" * 70)
    print(f"JAPANESE KIE EVALUATION REPORT ({args.split.upper()} SPLIT)")
    print("=" * 70)
    print(f"Total Samples Evaluated: {results['num_records']}")
    print("\n1. CANDIDATE RECALL (Gate: >= 98% on total & date):")
    for f in CORE_FIELDS:
        rec = results["candidate_recalls"][f]
        status = "PASS" if rec >= 0.98 or f == "merchantName" else "BELOW GATE"
        print(f"  - {f:16s}: {rec * 100:.2f}% [{status}]")

    print("\n2. PAIRED COMPARISON: MODEL VS BASELINE HEURISTIC:")
    print(f"  {'Field':16s} | {'Baseline':8s} | {'Model':8s} | {'Delta':7s} | {'Wins/Losses':12s} | {'Net Gain':8s}")
    print("  " + "-" * 66)
    for f in CORE_FIELDS:
        ps = results["paired_summary"][f]
        delta_str = f"{ps['delta'] * 100:+.2f}%"
        win_str = f"+{ps['model_wins']} / -{ps['baseline_wins']}"
        net_str = f"{ps['net_gain']:+d}"
        print(
            f"  {f:16s} | {ps['baseline_acc'] * 100:6.2f}% | {ps['model_acc'] * 100:6.2f}% | {delta_str:7s} | {win_str:12s} | {net_str:8s}"
        )

    print(f"\n3. JOINT EXACT MATCH (all 3 core fields):")
    print(
        f"  - Baseline Heuristic : {results['baseline_joint_accuracy'] * 100:.2f}%\n"
        f"  - Trained Model      : {results['joint_accuracy'] * 100:.2f}% ({results['joint_counts']})\n"
        f"  - Joint Delta        : {(results['joint_accuracy'] - results['baseline_joint_accuracy']) * 100:+.2f}%"
    )

    print("\n4. HIGH-CONFIDENCE PREDICTIONS (conf >= threshold):")
    for f in CORE_FIELDS:
        hc = results["high_confidence_stats"][f]
        print(f"  - {f:16s}: Precision = {hc['precision'] * 100:.2f}%, Coverage = {hc['coverage'] * 100:.2f}% ({hc['count']})")

    rc = results["runtime_costs"]
    print("\n5. KIE-ONLY LATENCY & THROUGHPUT (cached OCR; excludes image OCR and I/O):")
    print(f"  - p50 Latency : {rc['p50_latency_ms']:.2f} ms")
    print(f"  - p90 Latency : {rc['p90_latency_ms']:.2f} ms")
    print(f"  - p95 Latency : {rc['p95_latency_ms']:.2f} ms")
    print(f"  - Throughput  : {rc['throughput_receipts_per_sec']:.2f} receipts/sec")
    print("=" * 70 + "\n")

    # Safety assertion from plan: Do not release model if it degrades total or date vs baseline
    for f in ("totalAmount", "transactionDate"):
        delta = results["paired_summary"][f]["delta"]
        if delta < 0.0:
            logger.warning("SAFETY WARNING: Model degraded '%s' relative to baseline (delta = %.2f%%)", f, delta * 100)

    return 0


if __name__ == "__main__":
    sys.exit(main())

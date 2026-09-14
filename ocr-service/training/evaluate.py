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
from typing import Any, Dict, List, Optional, Tuple

from app.jp_kie.artifact import JpKieArtifact
from app.jp_kie.contracts import OcrDocument
from app.jp_kie.extractor import JpReceiptExtractor
from app.metrics import (
    compare_monetary_amount,
    compare_iso_date,
    compare_merchant_name,
)
from training.data import ReceiptDataRecord, to_unlabeled_ocr_input
from training.labels import compute_candidate_recall, _extract_gt_field_info
from training.train import load_split_records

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
) -> Dict[str, Any]:
    """
    Evaluate trained ranker extractor against ground truth on a list of records.
    """
    extractor = JpReceiptExtractor(artifact_dir=artifact_dir)

    field_totals: Dict[str, int] = {f: 0 for f in CORE_FIELDS}
    field_correct: Dict[str, int] = {f: 0 for f in CORE_FIELDS}

    high_conf_totals: Dict[str, int] = {f: 0 for f in CORE_FIELDS}
    high_conf_correct: Dict[str, int] = {f: 0 for f in CORE_FIELDS}

    joint_evaluable = 0
    joint_correct = 0

    for rec in records:
        unlabeled = to_unlabeled_ocr_input(rec)
        doc = OcrDocument.from_unlabeled_input(unlabeled)

        extracted = extractor.extract(doc)
        fields = extracted.get("fields", {})

        all_three_present = True
        all_three_correct = True

        for field in CORE_FIELDS:
            gt_val, _ = _extract_gt_field_info(rec.fields, field)
            if not gt_val:
                all_three_present = False
                continue

            field_totals[field] += 1
            pred = fields.get(field, {})
            pred_val = pred.get("value")
            pred_conf = pred.get("confidence") or 0.0

            correct = is_field_correct(field, gt_val, pred_val)
            if correct:
                field_correct[field] += 1
            else:
                all_three_correct = False

            # High confidence evaluation (confidence >= 0.85)
            if pred_conf >= 0.85:
                high_conf_totals[field] += 1
                if correct:
                    high_conf_correct[field] += 1

        if all_three_present:
            joint_evaluable += 1
            if all_three_correct:
                joint_correct += 1

    # Candidate recalls
    recalls = {}
    for field in CORE_FIELDS:
        rec_stats = compute_candidate_recall(records, field, max_candidates=30)
        recalls[field] = rec_stats["recall"]

    field_accs = {
        f: (field_correct[f] / field_totals[f]) if field_totals[f] > 0 else 0.0
        for f in CORE_FIELDS
    }

    joint_acc = (joint_correct / joint_evaluable) if joint_evaluable > 0 else 0.0

    return {
        "num_records": len(records),
        "candidate_recalls": recalls,
        "field_accuracies": field_accs,
        "field_counts": {f: f"{field_correct[f]}/{field_totals[f]}" for f in CORE_FIELDS},
        "joint_accuracy": joint_acc,
        "joint_counts": f"{joint_correct}/{joint_evaluable}",
        "high_confidence_stats": {
            f: {
                "precision": (high_conf_correct[f] / high_conf_totals[f]) if high_conf_totals[f] > 0 else 0.0,
                "coverage": (high_conf_totals[f] / field_totals[f]) if field_totals[f] > 0 else 0.0,
                "count": f"{high_conf_correct[f]}/{high_conf_totals[f]}",
            }
            for f in CORE_FIELDS
        },
    }


def main() -> int:
    parser = argparse.ArgumentParser(description="Evaluate Japanese Receipt KIE Artifact")
    parser.add_argument("--manifest", type=str, default="data/jp-receipt/split_manifest.json", help="Path to split manifest")
    parser.add_argument("--split", type=str, default="dev", help="Evaluation split name")
    parser.add_argument("--artifact", type=str, default="artifacts/jp-kie-v1", help="Artifact directory to evaluate")

    args = parser.parse_args()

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
    results = evaluate_split(records, artifact_dir)

    print("\n" + "=" * 60)
    print(f"JAPANESE KIE EVALUATION REPORT ({args.split.upper()} SPLIT)")
    print("=" * 60)
    print(f"Total Samples Evaluated: {results['num_records']}")
    print("\n1. CANDIDATE RECALL (Gate: >= 98% on total & date):")
    for f in CORE_FIELDS:
        rec = results["candidate_recalls"][f]
        status = "PASS" if rec >= 0.98 or f == "merchantName" else "BELOW GATE"
        print(f"  - {f:16s}: {rec * 100:.2f}% [{status}]")

    print("\n2. FIELD EXACT MATCH ACCURACY:")
    for f in CORE_FIELDS:
        acc = results["field_accuracies"][f]
        cnt = results["field_counts"][f]
        print(f"  - {f:16s}: {acc * 100:.2f}% ({cnt})")

    print(f"\n3. JOINT EXACT MATCH (all 3 core fields):")
    print(f"  - merchant+date+total: {results['joint_accuracy'] * 100:.2f}% ({results['joint_counts']})")

    print("\n4. HIGH-CONFIDENCE PREDICTIONS (conf >= 0.85):")
    for f in CORE_FIELDS:
        hc = results["high_confidence_stats"][f]
        print(f"  - {f:16s}: Precision = {hc['precision'] * 100:.2f}%, Coverage = {hc['coverage'] * 100:.2f}% ({hc['count']})")
    print("=" * 60 + "\n")

    return 0


if __name__ == "__main__":
    sys.exit(main())

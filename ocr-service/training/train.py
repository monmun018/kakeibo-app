"""
Japanese Receipt KIE CatBoost Ranker Training CLI (Task 5).

Trains per-field CatBoost rankers on grouped candidate rows, performs out-of-fold
confidence calibration, tunes decision thresholds on validation split, and locks
the resulting weights into a checksummed artifact bundle.
"""

from __future__ import annotations

import argparse
import json
import logging
import os
from pathlib import Path
import subprocess
import sys
from typing import Any, Dict, List, Optional, Sequence, Tuple

from catboost import CatBoostRanker, Pool

from sklearn.model_selection import GroupKFold

from app.jp_kie.artifact import JpKieArtifact
from app.jp_kie.candidates import generate_candidates
from app.jp_kie.contracts import FieldCandidate, OcrDocument
from app.jp_kie.features import extract_candidate_dataset_rows, FEATURE_SCHEMA_VERSION
from training.calibrate import PlattCalibrator, tune_decision_threshold
from training.data import ReceiptDataRecord, load_split_records
from training.ocr_cache import OcrCache, load_ocr_document, load_pinned_cache, identity_sha256
from training.evaluate import evaluate_split
from training.labels import align_labels, _extract_gt_field_info

logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(message)s")
logger = logging.getLogger(__name__)

CORE_FIELDS = ("totalAmount", "transactionDate", "merchantName")


def get_current_git_commit() -> str:
    """Retrieve current Git commit SHA."""
    commit = os.environ.get("GIT_COMMIT")
    if commit:
        return commit.strip()
    try:
        res = subprocess.run(["git", "rev-parse", "HEAD"], capture_output=True, text=True, check=True)
        return res.stdout.strip()
    except Exception:
        for p in (Path(".git/HEAD"), Path("../.git/HEAD")):
            if p.exists():
                content = p.read_text().strip()
                if content.startswith("ref: "):
                    ref_p = p.parent / content[5:].strip()
                    if ref_p.exists():
                        return ref_p.read_text().strip()
                return content
        return "unknown"



def build_ranking_dataset(
    records: Sequence[ReceiptDataRecord],
    field: str,
    *,
    cache: Optional[OcrCache] = None,
    root: Optional[Path] = None,
) -> Tuple[List[List[float]], List[int], List[int], List[str]]:
    """
    Build tabular ranking dataset for CatBoost:
    Returns (X_matrix, y_relevance, group_ids, feature_names).
    """
    all_rows: List[List[float]] = []
    all_labels: List[int] = []
    all_groups: List[int] = []
    feature_names: List[str] = []

    group_counter = 0

    for rec in records:
        doc = load_ocr_document(rec, cache, root)

        candidates = generate_candidates(doc, field=field, max_candidates=30)
        feat_rows, f_names = extract_candidate_dataset_rows(doc, candidates)
        if not feature_names and f_names:
            feature_names = f_names

        alignment = align_labels(candidates, rec.to_dict(), field=field, ocr_document=doc)

        for feat_dict, rel in zip(feat_rows, alignment.relevance_scores):
            row = [float(feat_dict.get(fn, 0.0)) for fn in feature_names]
            all_rows.append(row)
            all_labels.append(rel)
            all_groups.append(group_counter)

        group_counter += 1

    return all_rows, all_labels, all_groups, feature_names


def compute_oof_top1_predictions(
    train_records: Sequence[ReceiptDataRecord],
    field: str,
    seed: int = 42,
    n_splits: int = 5,
    iterations: int = 200,
    depth: int = 4,
    learning_rate: float = 0.05,
    *,
    cache: Optional[OcrCache] = None,
    root: Optional[Path] = None,
) -> Tuple[List[float], List[int]]:
    """
    Compute grouped out-of-fold top-1 candidate predictions on training split.
    Uses GroupKFold by store/layout cluster to prevent data leakage across folds.
    """
    logger.info("Computing %d-fold Grouped Out-of-Fold calibration for '%s'...", n_splits, field)
    groups = [rec.group_id if rec.group_id else f"rec_{rec.image_id}" for rec in train_records]
    unique_groups = list(set(groups))
    n_splits = min(n_splits, len(unique_groups))
    if n_splits <= 1:
        return [], []

    gkf = GroupKFold(n_splits=n_splits)
    oof_top1_scores: List[float] = []
    oof_top1_labels: List[int] = []

    records_arr = list(train_records)
    for fold, (train_idx, val_idx) in enumerate(gkf.split(records_arr, groups=groups)):
        fold_train = [records_arr[i] for i in train_idx]
        fold_val = [records_arr[i] for i in val_idx]

        X_tr, y_tr, g_tr, _ = build_ranking_dataset(fold_train, field, cache=cache, root=root)
        X_val, y_val, g_val, _ = build_ranking_dataset(fold_val, field, cache=cache, root=root)

        if not X_tr or not X_val:
            continue

        pool_tr = Pool(data=X_tr, label=y_tr, group_id=g_tr)
        model = CatBoostRanker(
            loss_function="PairLogit",
            iterations=iterations,
            depth=depth,
            learning_rate=learning_rate,
            random_seed=seed + fold,
            verbose=False,
        )
        model.fit(pool_tr, verbose=False)

        val_preds = model.predict(X_val)

        # Collect top-1 predicted candidate per group in validation fold
        grp_scores: Dict[int, List[float]] = {}
        grp_labels: Dict[int, List[int]] = {}
        for p, y, g in zip(val_preds, y_val, g_val):
            grp_scores.setdefault(g, []).append(float(p))
            grp_labels.setdefault(g, []).append(y)

        for g, scores in grp_scores.items():
            labels = grp_labels[g]
            b_idx = max(range(len(scores)), key=lambda i: scores[i])
            oof_top1_scores.append(scores[b_idx])
            oof_top1_labels.append(1 if labels[b_idx] > 0 else 0)

    logger.info(
        "Field '%s' OOF Top-1 collected %d samples (positives=%d, negatives=%d)",
        field, len(oof_top1_scores), sum(oof_top1_labels), len(oof_top1_labels) - sum(oof_top1_labels)
    )
    return oof_top1_scores, oof_top1_labels


def train_field_ranker(
    train_records: Sequence[ReceiptDataRecord],
    val_records: Sequence[ReceiptDataRecord],
    field: str,
    output_dir: Path,
    seed: int = 42,
    iterations: int = 300,
    depth: int = 4,
    learning_rate: float = 0.05,
    *,
    cache: Optional[OcrCache] = None,
    root: Optional[Path] = None,
) -> Tuple[str, float, Dict[str, float], List[str]]:
    """
    Train CatBoost ranker for a field, calibrate confidence via grouped out-of-fold,
    tune threshold, and save weights.
    Returns (model_filename, tuned_threshold, calibrator_dict, feature_names).
    """
    logger.info("=== Training Ranker for '%s' (seed=%d, depth=%d, iters=%d) ===", field, seed, depth, iterations)

    # 1. Grouped Out-of-fold calibration on train split
    oof_scores, oof_labels = compute_oof_top1_predictions(
        train_records,
        field=field,
        seed=seed,
        n_splits=5,
        iterations=min(200, iterations),
        depth=depth,
        learning_rate=learning_rate,
        cache=cache,
        root=root,
    )
    if oof_scores:
        calibrator = PlattCalibrator.fit(oof_scores, oof_labels)
    else:
        calibrator = PlattCalibrator(scale=1.0, bias=0.0)

    # 2. Train production model on full training split
    X_train, y_train, groups_train, feat_names = build_ranking_dataset(train_records, field, cache=cache, root=root)
    X_val, y_val, groups_val, _ = build_ranking_dataset(val_records, field, cache=cache, root=root)

    train_pool = Pool(data=X_train, label=y_train, group_id=groups_train)
    val_pool = Pool(data=X_val, label=y_val, group_id=groups_val) if X_val else None

    ranker = CatBoostRanker(
        loss_function="PairLogit",
        iterations=iterations,
        depth=depth,
        learning_rate=learning_rate,
        random_seed=seed,
        verbose=50,
    )

    ranker.fit(train_pool, eval_set=val_pool, early_stopping_rounds=30, verbose=False)

    # Save model weights (.cbm)
    model_filename = f"model_{field}.cbm"
    model_path = output_dir / model_filename
    ranker.save_model(str(model_path))

    # 3. Tune decision threshold on validation set using the calibrated ranker
    if X_val:
        val_preds = ranker.predict(X_val)
        group_scores_val: Dict[int, List[float]] = {}
        group_labels_val: Dict[int, List[int]] = {}
        for p, y, g in zip(val_preds, y_val, groups_val):
            group_scores_val.setdefault(g, []).append(float(p))
            group_labels_val.setdefault(g, []).append(y)

        top1_scores_val: List[float] = []
        top1_correct_val: List[bool] = []
        for g, scores in group_scores_val.items():
            labels = group_labels_val[g]
            b_idx = max(range(len(scores)), key=lambda i: scores[i])
            top1_scores_val.append(scores[b_idx])
            top1_correct_val.append(labels[b_idx] > 0)

        val_calib = calibrator.calibrate_many(top1_scores_val)
        threshold, stats = tune_decision_threshold(val_calib, top1_correct_val)
        logger.info(
            "Field '%s' tuned threshold: %.2f (Precision=%.3f, Coverage=%.3f)",
            field, threshold, stats.get("precision", 0.0), stats.get("coverage", 0.0)
        )
    else:
        threshold = 0.50

    return model_filename, threshold, calibrator.to_dict(), feat_names


def main() -> int:
    parser = argparse.ArgumentParser(description="Train Japanese Receipt KIE CatBoost Ranker")
    parser.add_argument("--manifest", type=str, default="data/jp-receipt/split_manifest.json", help="Path to split manifest")
    parser.add_argument("--split", choices=("train",), default="train", help="Training split name")
    parser.add_argument("--validation-split", choices=("dev",), default="dev", help="Validation split name")
    parser.add_argument("--ocr-cache", required=True, help="Runtime OCR JSONL cache")
    parser.add_argument("--ocr-identity", required=True, help="Pinned OCR identity JSON")
    parser.add_argument("--output", type=str, default="artifacts/jp-kie-v1", help="Output artifact directory")
    parser.add_argument("--seed", type=int, default=42, help="Random seed")
    parser.add_argument("--iterations", type=int, default=300, help="Max CatBoost iterations")
    parser.add_argument("--depth", type=int, default=4, help="Tree depth")
    parser.add_argument("--learning-rate", type=float, default=0.05, help="Learning rate")

    args = parser.parse_args()
    cache = load_pinned_cache(args.ocr_cache, args.ocr_identity)

    manifest_path = Path(args.manifest)
    if not manifest_path.exists():
        logger.error("Manifest not found: %s", manifest_path)
        return 1

    with open(manifest_path, "r", encoding="utf-8") as f:
        manifest_meta = json.load(f)

    out_dir = Path(args.output)
    out_dir.mkdir(parents=True, exist_ok=True)

    train_records = load_split_records(manifest_path, args.split)
    val_records = load_split_records(manifest_path, args.validation_split)

    if not train_records:
        logger.error("No training records loaded.")
        return 1

    thresholds: Dict[str, float] = {}
    calibrators: Dict[str, Any] = {}
    feature_names: List[str] = []

    for field in CORE_FIELDS:
        _, thresh, calib, f_names = train_field_ranker(
            train_records=train_records,
            val_records=val_records,
            field=field,
            output_dir=out_dir,
            seed=args.seed,
            iterations=args.iterations,
            depth=args.depth,
            learning_rate=args.learning_rate,
            cache=cache,
            root=manifest_path.parent,
        )
        thresholds[field] = thresh
        calibrators[field] = calib
        if not feature_names:
            feature_names = f_names

    # Build initial locked artifact container
    artifact = JpKieArtifact(
        artifact_version="jp-kie-v1",
        profile="jp-receipt-v1",
        feature_schema_version=FEATURE_SCHEMA_VERSION,
        feature_names=feature_names,
        ocr_engine="ppocr",
        ocr_model_hash=identity_sha256(cache.identity),
        split_fingerprint_sha256=manifest_meta.get("fingerprint_sha256", ""),
        git_commit=get_current_git_commit(),
        thresholds=thresholds,
        calibrators=calibrators,
        model_card={
            "model_name": "jp-receipt-catboost-ranker",
            "model_version": "jp-kie-v1",
            "market": "JP",
            "locale": "ja-JP",
            "supported_fields": list(CORE_FIELDS) + ["currency"],
            "limitations": "Strictly single-page Japanese receipts. External AI fallback forbidden.",
            "training_samples": len(train_records),
            "validation_samples": len(val_records),
            "split_fingerprint_sha256": manifest_meta.get("fingerprint_sha256", ""),
            "license": "Internal Proprietary",
            "ocr_identity": cache.identity,
        },
    )

    artifact.save(out_dir)

    # Evaluate dev split to populate model card with true evaluation metrics and runtime costs
    if val_records:
        logger.info("Evaluating validation split to populate model card metrics and runtime costs...")
        eval_results = evaluate_split(val_records, out_dir, cache=cache, root=manifest_path.parent)
        artifact.model_card = {
            "model_name": "jp-receipt-catboost-ranker",
            "model_version": "jp-kie-v1",
            "profile": "jp-receipt-v1",
            "market": "JP",
            "locale": "ja-JP",
            "dataset_revision": manifest_meta.get("revision", "unknown"),
            "split_fingerprint_sha256": manifest_meta.get("fingerprint_sha256", ""),
            "git_commit": get_current_git_commit(),
            "ocr_engine": "ppocr",
            "ocr_model_hash": identity_sha256(cache.identity),
            "ocr_identity": cache.identity,
            "training_samples": len(train_records),
            "validation_samples": len(val_records),
            "supported_fields": list(CORE_FIELDS) + ["currency"],
            "limitations": "Strictly single-page Japanese receipts. External AI fallback forbidden.",
            "hyperparameters": {
                "loss_function": "PairLogit",
                "iterations": args.iterations,
                "depth": args.depth,
                "learning_rate": args.learning_rate,
                "calibration": "5-fold grouped out-of-fold Platt scaling with Bayesian target smoothing",
            },
            "evaluation_metrics_dev": {
                "candidate_recalls": eval_results["candidate_recalls"],
                "field_accuracies": eval_results["field_accuracies"],
                "joint_accuracy": eval_results["joint_accuracy"],
                "high_confidence_stats": eval_results["high_confidence_stats"],
            },
            "baseline_comparison_dev": {
                "baseline_field_accuracies": eval_results["baseline_accuracies"],
                "baseline_joint_accuracy": eval_results["baseline_joint_accuracy"],
                "paired_summary": eval_results["paired_summary"],
            },
            "measured_runtime_costs": eval_results["runtime_costs"],
            "license": "Internal Proprietary",
        }
        artifact.save(out_dir)

    logger.info("Artifact successfully created, evaluated, and locked at %s", out_dir)
    return 0


if __name__ == "__main__":
    sys.exit(main())

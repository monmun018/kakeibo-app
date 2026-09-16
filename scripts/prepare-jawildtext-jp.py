#!/usr/bin/env python3
"""
Canonical dataset preparation and clean split script for Japanese receipts (JaWildText).

Replaces the exploratory 200-sample benchmark script (download-jawildtext-benchmark.py).
Guarantees:
1. Full structure preservation: all polygon IDs, coordinates, and raw field values are retained.
2. No currency ground truth is synthesized or injected (strictly no 'currency: JPY').
3. 200 exploratory benchmark samples are identified in the Exposure Registry.
4. Groups are clustered by store and layout to prevent template leakage.
5. All exposed groups are barred from the blind_test split (only train/dev).
6. Deterministic replay and cryptographic split fingerprinting.
"""

from __future__ import annotations

import argparse
import logging
import os
from pathlib import Path
import sys
import time

# Add ocr-service to sys.path
SCRIPT_DIR = Path(__file__).resolve().parent
REPO_ROOT = SCRIPT_DIR.parent
OCR_SERVICE_DIR = REPO_ROOT / "ocr-service"
if str(OCR_SERVICE_DIR) not in sys.path:
    sys.path.insert(0, str(OCR_SERVICE_DIR))

from training.data import (
    DEFAULT_JAWILDTEXT_REVISION,
    DEFAULT_JAWILDTEXT_SUBSET,
    DEFAULT_SEED,
    ReceiptDataRecord,
    ingest_jawildtext,
)

logging.basicConfig(
    level=logging.INFO,
    format="%(asctime)s [%(levelname)s] %(message)s",
)
logger = logging.getLogger("prepare-jawildtext-jp")


def compute_directory_size(path: Path) -> int:
    """Compute total size in bytes of all files under a directory."""
    if not path.exists():
        return 0
    total = 0
    for root, _, files in os.walk(path):
        for f in files:
            p = Path(root) / f
            try:
                total += p.stat().st_size
            except OSError:
                pass
    return total


def format_bytes(size: int) -> str:
    """Format byte count into human-readable representation."""
    for unit in ("B", "KB", "MB", "GB", "TB"):
        if size < 1024.0:
            return f"{size:.2f} {unit}"
        size /= 1024.0
    return f"{size:.2f} PB"


def main() -> None:
    parser = argparse.ArgumentParser(
        description="Prepare JaWildText dataset with clean group-disjoint split protocol."
    )
    parser.add_argument(
        "--revision",
        type=str,
        default=DEFAULT_JAWILDTEXT_REVISION,
        help=f"Dataset revision git commit hash (default: {DEFAULT_JAWILDTEXT_REVISION})",
    )
    parser.add_argument(
        "--subset",
        type=str,
        default=DEFAULT_JAWILDTEXT_SUBSET,
        help=f"Dataset configuration/subset name (default: {DEFAULT_JAWILDTEXT_SUBSET})",
    )
    parser.add_argument(
        "--output",
        type=str,
        default="ocr-service/data/jp-receipt",
        help="Target output directory (default: ocr-service/data/jp-receipt)",
    )
    parser.add_argument(
        "--manifest-only",
        action="store_true",
        help="Generate and save split_manifest.json without writing images or record JSONs",
    )
    parser.add_argument(
        "--seed",
        type=int,
        default=DEFAULT_SEED,
        help=f"Random seed for deterministic split (default: {DEFAULT_SEED})",
    )
    parser.add_argument(
        "--max-samples",
        type=int,
        default=None,
        help="Optional maximum number of samples to ingest (for testing/smoke runs)",
    )
    parser.add_argument(
        "--benchmark-dir",
        type=str,
        default=str(OCR_SERVICE_DIR / "data" / "benchmark_jawildtext_200"),
        help="Directory of exploratory benchmark samples to augment exposure registry",
    )
    parser.add_argument(
        "--offline",
        action="store_true",
        help="Run in offline mock mode using synthesized test records",
    )

    args = parser.parse_args()

    out_dir = Path(args.output)
    if not out_dir.is_absolute():
        out_dir = REPO_ROOT / out_dir

    logger.info("=== JaWildText JP Clean Ingestion & Split Protocol ===")
    logger.info("Revision: %s", args.revision)
    logger.info("Subset: %s", args.subset)
    logger.info("Output Dir: %s", out_dir)
    logger.info("Manifest Only: %s", args.manifest_only)
    logger.info("Seed: %d", args.seed)
    if args.max_samples:
        logger.info("Max samples: %d", args.max_samples)

    start_time = time.time()

    mock_records = None
    if args.offline:
        logger.info("Offline mode requested. Creating mock records...")
        mock_records = []
        for i in range(args.max_samples or 50):
            img_id = str(i + 1)
            mock_records.append(
                ReceiptDataRecord(
                    image_id=img_id,
                    filename=f"{img_id.zfill(4)}.jpg",
                    subset=args.subset,
                    fields={
                        "store_name": {"value": f"Store {i % 10}", "polygon_ids": ["p1"]},
                        "date": {"value": "2026-09-14", "polygon_ids": ["p2"]},
                        "total_amount": {"value": "¥1000", "polygon_ids": ["p3"]},
                    },
                    polygons=[
                        {"polygon_id": "p1", "polygon": [[0, 0], [10, 0], [10, 10], [0, 10]], "text": f"Store {i % 10}"},
                        {"polygon_id": "p2", "polygon": [[0, 20], [10, 20], [10, 30], [0, 30]], "text": "2026-09-14"},
                        {"polygon_id": "p3", "polygon": [[0, 40], [10, 40], [10, 50], [0, 50]], "text": "¥1000"},
                    ],
                )
            )

    manifest, records = ingest_jawildtext(
        revision=args.revision,
        subset=args.subset,
        output_dir=out_dir,
        manifest_only=args.manifest_only,
        seed=args.seed,
        mock_records=mock_records,
        max_samples=args.max_samples,
        benchmark_dir=args.benchmark_dir,
    )

    elapsed = time.time() - start_time
    total_size = compute_directory_size(out_dir)

    print("\n" + "=" * 60)
    print("INGESTION & SPLIT AUDIT SUMMARY")
    print("=" * 60)
    print(f"Total Samples Ingested:   {manifest.counts['total']}")
    print(f"Total Layout Groups:      {manifest.counts['groups_total']}")
    print(f"Split Fingerprint SHA256: {manifest.fingerprint_sha256}")
    print(f"Disjoint Violation:       {manifest.disjoint_violation}")
    print("-" * 60)
    print("SPLIT DISTRIBUTION:")
    for split_name in ("train", "dev", "blind_test"):
        count = manifest.counts.get(split_name, 0)
        ratio = manifest.actual_ratios.get(split_name, 0.0)
        target = manifest.target_ratios.get(split_name, 0.0)
        groups = manifest.counts.get(f"groups_{split_name}", 0)
        print(f"  {split_name:<11}: {count:>4} samples ({ratio:>6.2%}, target {target:>6.2%}) in {groups} groups")
    print("-" * 60)
    print("EXPOSURE REGISTRY BREAKDOWN:")
    print(f"  Total Exposed Samples:    {manifest.counts.get('exposed_total', 0)}")
    print(f"  Exposed in Train:         {manifest.counts.get('exposed_in_train', 0)}")
    print(f"  Exposed in Dev:           {manifest.counts.get('exposed_in_dev', 0)}")
    print(f"  Exposed in Blind Test:    {manifest.counts.get('exposed_in_blind_test', 0)} (STRICTLY 0)")
    print("-" * 60)
    print(f"Elapsed Time:             {elapsed:.2f}s")
    print(f"Disk Usage on Output:     {format_bytes(total_size)} ({total_size:,} bytes)")
    print(f"Manifest File:            {out_dir / 'split_manifest.json'}")
    print("=" * 60 + "\n")


if __name__ == "__main__":
    main()

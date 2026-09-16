"""
Japanese receipt KIE training and dataset preparation package.

Provides clean dataset ingestion, exposure tracking, group-based split protocols,
feature extraction, and candidate ranker training for Japanese receipts.
"""

from .data import (
    ReceiptDataRecord,
    SplitManifest,
    SplitResult,
    ingest_jawildtext,
    split_dataset,
    register_exposure,
    assign_groups,
    to_unlabeled_ocr_input,
    apply_training_augmentation,
)

__all__ = [
    "ReceiptDataRecord",
    "SplitManifest",
    "SplitResult",
    "ingest_jawildtext",
    "split_dataset",
    "register_exposure",
    "assign_groups",
    "to_unlabeled_ocr_input",
    "apply_training_augmentation",
]

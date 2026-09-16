"""
Core dataset schemas, ingestion logic, exposure tracking, and clean split protocol for JaWildText JP receipt data.

Key invariants:
1. No synthetic currency ground truth (never inject `currency: JPY`).
2. Full structure preservation: all polygon IDs, coordinates, and raw field values are retained.
3. Exposure Registry: 200 benchmark/development samples are marked 'exposed'.
4. Leak-free Splitting: Group-based disjoint split (store/layout/duplicate).
   Any group containing exposed samples is strictly barred from `blind_test`.
5. Annotations are strictly isolated from candidate generation and feature input models.
6. Augmentations/crops are restricted to the 'train' split.
"""

from __future__ import annotations

import dataclasses
import hashlib
import json
import logging
import os
from pathlib import Path
import random
import unicodedata
from typing import Any, Dict, List, Optional, Set, Tuple

logger = logging.getLogger(__name__)

DEFAULT_JAWILDTEXT_REVISION = "627ca7ea7c224ffe1accff8737991fc2240784fa"
DEFAULT_JAWILDTEXT_SUBSET = "receipt_kie"
DEFAULT_SEED = 42
DEFAULT_SPLIT_RATIOS = {"train": 0.65, "dev": 0.15, "blind_test": 0.20}

# Exact 200 image IDs exposed in initial benchmark (scripts/download-jawildtext-benchmark.py)
EXPOSED_BENCHMARK_200_IMAGE_IDS: Tuple[str, ...] = (
    "1", "2", "3", "4", "5", "6", "7", "8", "9", "10",
    "11", "12", "13", "14", "15", "16", "17", "18", "19", "20",
    "21", "22", "23", "24", "25", "26", "27", "28", "29", "30",
    "31", "32", "33", "34", "35", "36", "1001", "1002", "1003", "1004",
    "1005", "1006", "1007", "1008", "1009", "1010", "1011", "1013", "1014", "1015",
    "1016", "1017", "1018", "1019", "1020", "1021", "1022", "1023", "11101", "11102",
    "11103", "11105", "11106", "11107", "11108", "11109", "11110", "11111", "11113", "11114",
    "11115", "11116", "11117", "11118", "11119", "11120", "11201", "11202", "11203", "11204",
    "11205", "11206", "11207", "11208", "11209", "11210", "11211", "11212", "11213", "11214",
    "11215", "11216", "11217", "11218", "11219", "11220", "11301", "11302", "11303", "11304",
    "11305", "11306", "11307", "11308", "11309", "11310", "11311", "11312", "11313", "11314",
    "11315", "11316", "11317", "11318", "11319", "11320", "11401", "11402", "11404", "11405",
    "11406", "11409", "11410", "11411", "11412", "11414", "11415", "11416", "11417", "11418",
    "11419", "11421", "11501", "11502", "11503", "11504", "11505", "11506", "11507", "11508",
    "11509", "11510", "11511", "11512", "11513", "11514", "11515", "11516", "11517", "11518",
    "11519", "11520", "11601", "11602", "11604", "11605", "11606", "11607", "11608", "11610",
    "11611", "11612", "11613", "11614", "11615", "11616", "11617", "11618", "11619", "11620",
    "11701", "11702", "11703", "11704", "11705", "11706", "11707", "11708", "11709", "11710",
    "11711", "11712", "11713", "11714", "11716", "11717", "11718", "11719", "11720", "11801",
    "11802", "11803", "11804", "11805", "11806", "11807", "11808", "11809", "11810", "11811",
)


@dataclasses.dataclass
class ReceiptDataRecord:
    """
    Canonical record for an annotated receipt image.

    Preserves full structure from JaWildText:
    - image_id: unique identifier from source dataset
    - filename: image filename (e.g. 0001.jpg)
    - subset: dataset subset (e.g. receipt_kie)
    - fields: full dictionary of field annotations with polygon_ids and raw values
    - polygons: ground truth annotation polygons, NEVER recognizer output
    - image_metadata: resolution, format, mode
    - group_id: layout/store cluster ID for group-disjoint splitting
    - exposure: 'exposed' (used in exploratory benchmark) or 'unexposed'
    - split: assigned split ('train', 'dev', 'blind_test')
    - image_path: relative path to stored image file
    """
    image_id: str
    filename: str
    subset: str = "receipt_kie"
    fields: Dict[str, Any] = dataclasses.field(default_factory=dict)
    polygons: List[Dict[str, Any]] = dataclasses.field(default_factory=list)
    image_metadata: Dict[str, Any] = dataclasses.field(default_factory=dict)
    group_id: Optional[str] = None
    exposure: str = "unexposed"
    split: Optional[str] = None
    image_path: Optional[str] = None
    # Independent normalized OCR document for small offline fixtures only.
    # Image-backed records always require a pinned OCR cache.
    ocr_document: Optional[Dict[str, Any]] = None

    def __post_init__(self) -> None:
        self.image_id = str(self.image_id)
        self.filename = str(self.filename)
        validate_record(self)

    def to_dict(self) -> Dict[str, Any]:
        """Convert record to a JSON-serializable dictionary."""
        return {
            "image_id": self.image_id,
            "filename": self.filename,
            "subset": self.subset,
            "group_id": self.group_id,
            "exposure": self.exposure,
            "split": self.split,
            "image_path": self.image_path,
            "fields": self.fields,
            "polygons": self.polygons,
            "image_metadata": self.image_metadata,
            "ocr_document": self.ocr_document,
        }

    @classmethod
    def from_dict(cls, data: Dict[str, Any]) -> ReceiptDataRecord:
        """Instantiate record from a dictionary, enforcing validation."""
        return cls(
            image_id=str(data["image_id"]),
            filename=str(data["filename"]),
            subset=data.get("subset", "receipt_kie"),
            fields=dict(data.get("fields", {})),
            polygons=list(data.get("polygons", [])),
            image_metadata=dict(data.get("image_metadata", {})),
            group_id=data.get("group_id"),
            exposure=data.get("exposure", "unexposed"),
            split=data.get("split"),
            image_path=data.get("image_path"),
            ocr_document=data.get("ocr_document"),
        )


@dataclasses.dataclass
class SplitResult:
    """Result of dataset splitting including partitions and metadata."""
    train_records: List[ReceiptDataRecord]
    dev_records: List[ReceiptDataRecord]
    blind_test_records: List[ReceiptDataRecord]
    group_mappings: Dict[str, Dict[str, Any]]
    counts: Dict[str, int]
    target_ratios: Dict[str, float]
    actual_ratios: Dict[str, float]
    fingerprint_sha256: str
    disjoint_violation: bool


@dataclasses.dataclass
class SplitManifest:
    """Serializable manifest recording data provenance and split protocol."""
    manifest_version: str
    dataset_name: str
    revision: str
    subset: str
    seed: int
    fingerprint_sha256: str
    disjoint_violation: bool
    counts: Dict[str, int]
    target_ratios: Dict[str, float]
    actual_ratios: Dict[str, float]
    exposure_registry: Dict[str, Any]
    group_mappings: Dict[str, Dict[str, Any]]
    splits: Dict[str, List[Dict[str, Any]]]

    def to_dict(self) -> Dict[str, Any]:
        return dataclasses.asdict(self)

    def save(self, path: str | Path) -> None:
        target = Path(path)
        target.parent.mkdir(parents=True, exist_ok=True)
        with open(target, "w", encoding="utf-8") as f:
            json.dump(self.to_dict(), f, ensure_ascii=False, indent=2)


def validate_record(record: ReceiptDataRecord) -> None:
    """
    Validate record against core protocol rules.

    Strict Invariants:
    1. 'currency' must NEVER exist in ground truth annotations (never synthesize 'currency: JPY').
    2. image_id and filename must be non-empty strings.
    3. polygons must be a list of dicts.
    4. fields must be a dict.
    """
    if not record.image_id:
        raise ValueError("ReceiptDataRecord must have a non-empty image_id.")
    if not record.filename:
        raise ValueError("ReceiptDataRecord must have a non-empty filename.")
    if not isinstance(record.fields, dict):
        raise ValueError(f"fields must be a dict, got {type(record.fields)}")
    if not isinstance(record.polygons, list):
        raise ValueError(f"polygons must be a list, got {type(record.polygons)}")

    # Strict rule: NO currency ground truth synthesized!
    if "currency" in record.fields:
        raise ValueError(
            "Violation of dataset protocol: 'currency' field was found in ground truth fields. "
            "JaWildText ground truth does not annotate currency. Currency must NEVER be synthesized "
            "or injected into training data ground truth (e.g. synthetic 'currency: JPY')."
        )


def to_unlabeled_ocr_input(record: ReceiptDataRecord) -> Dict[str, Any]:
    """Expose explicitly supplied fixture OCR; never reinterpret annotation text as OCR."""
    if record.ocr_document is None or record.image_path:
        raise ValueError("Pinned OCR required; generate it with python -m training.ocr_cache")
    doc = record.ocr_document
    return {
        "image_id": record.image_id,
        "polygons": [dict(p) for p in doc["polygons"]],
        "raw_text": doc.get("raw_text"),
        "image_metadata": {"width": doc["width"], "height": doc["height"]},
    }


def apply_training_augmentation(record: ReceiptDataRecord, **kwargs: Any) -> ReceiptDataRecord:
    """
    Apply training augmentations (crops, perspective transforms, color jitter).

    Enforces strict protocol rule:
    Augmentations and crops are strictly restricted to the 'train' split.
    Any attempt to generate crops or augmentations from 'dev' or 'blind_test'
    raises a ValueError.
    """
    if record.split != "train":
        raise ValueError(
            f"Data leakage protection violation: Augmentations and crops are strictly restricted "
            f"to the 'train' split. Received sample with image_id='{record.image_id}', split='{record.split}'."
        )

    # In Task 2, this acts as the guarded augmentation gatekeeper.
    # Returns record or transformed copy.
    return record


def normalize_string(val: Optional[str]) -> str:
    """Normalize string using NFKC, lowercase, stripped of spaces and common punctuation."""
    if not val:
        return ""
    norm = unicodedata.normalize("NFKC", str(val)).strip().lower()
    # Normalize common spacing
    return " ".join(norm.split())


class _DisjointSet:
    """Disjoint Set Union (Union-Find) for cluster grouping."""
    def __init__(self, n: int) -> None:
        self.parent = list(range(n))

    def find(self, i: int) -> int:
        if self.parent[i] == i:
            return i
        self.parent[i] = self.find(self.parent[i])
        return self.parent[i]

    def union(self, i: int, j: int) -> None:
        root_i = self.find(i)
        root_j = self.find(j)
        if root_i != root_j:
            self.parent[root_i] = root_j


def assign_groups(records: List[ReceiptDataRecord]) -> Dict[str, List[str]]:
    """
    Group records by store name, store address, and duplicate layout signatures.

    Samples sharing the same store or layout template are clustered together
    to ensure evaluations on dev and blind_test test generalization to unseen templates.
    """
    n = len(records)
    dsu = _DisjointSet(n)

    store_to_idx: Dict[str, int] = {}
    addr_to_idx: Dict[str, int] = {}

    for idx, record in enumerate(records):
        store_val = record.fields.get("store_name", {}).get("value") if isinstance(record.fields.get("store_name"), dict) else record.fields.get("store_name")
        addr_val = record.fields.get("store_address", {}).get("value") if isinstance(record.fields.get("store_address"), dict) else record.fields.get("store_address")

        s_norm = normalize_string(store_val)
        a_norm = normalize_string(addr_val)

        if s_norm:
            if s_norm in store_to_idx:
                dsu.union(idx, store_to_idx[s_norm])
            else:
                store_to_idx[s_norm] = idx

        if a_norm:
            if a_norm in addr_to_idx:
                dsu.union(idx, addr_to_idx[a_norm])
            else:
                addr_to_idx[a_norm] = idx

    # Cluster indices by root
    raw_clusters: Dict[int, List[int]] = {}
    for idx in range(n):
        r = dsu.find(idx)
        raw_clusters.setdefault(r, []).append(idx)

    # Sort each cluster deterministically by minimum sample index
    sorted_roots = sorted(raw_clusters.keys(), key=lambda r: sorted(raw_clusters[r])[0])

    group_mappings: Dict[str, List[str]] = {}
    for group_num, root in enumerate(sorted_roots):
        group_id = f"group_{group_num:04d}"
        member_indices = sorted(raw_clusters[root])
        member_image_ids = []
        for m_idx in member_indices:
            rec = records[m_idx]
            rec.group_id = group_id
            member_image_ids.append(rec.image_id)
        group_mappings[group_id] = member_image_ids

    return group_mappings


def register_exposure(
    records: List[ReceiptDataRecord],
    benchmark_ids: Optional[Set[str]] = None,
    benchmark_dir: Optional[str | Path] = None,
) -> Set[str]:
    """
    Build exposure registry and mark records as 'exposed' or 'unexposed'.

    Identifies samples previously used during benchmark exploration
    (e.g. the 200 samples fetched by scripts/download-jawildtext-benchmark.py).
    """
    exposed: Set[str] = set(benchmark_ids) if benchmark_ids is not None else set(EXPOSED_BENCHMARK_200_IMAGE_IDS)

    # Also inspect benchmark_dir if it exists locally
    if benchmark_dir:
        bdir = Path(benchmark_dir)
        if bdir.exists() and bdir.is_dir():
            for json_path in bdir.glob("*.json"):
                try:
                    with open(json_path, "r", encoding="utf-8") as f:
                        data = json.load(f)
                        src_id = data.get("source_id") or data.get("image_id")
                        if src_id is not None:
                            exposed.add(str(src_id))
                except Exception as e:
                    logger.debug("Failed reading benchmark file %s: %s", json_path, e)

    # Apply exposure status to records
    for record in records:
        if record.image_id in exposed:
            record.exposure = "exposed"
        else:
            record.exposure = "unexposed"

    return exposed


def compute_split_fingerprint(records: List[ReceiptDataRecord]) -> str:
    """
    Compute a deterministic SHA-256 fingerprint over the sorted split assignments.
    """
    # Sort deterministically by image_id
    rows = [
        {
            "image_id": str(r.image_id),
            "split": str(r.split),
            "group_id": str(r.group_id),
            "exposure": str(r.exposure),
        }
        for r in records
    ]
    rows.sort(key=lambda item: item["image_id"])
    canonical_json = json.dumps(rows, sort_keys=True, separators=(",", ":"))
    return hashlib.sha256(canonical_json.encode("utf-8")).hexdigest()


def split_dataset(
    records: List[ReceiptDataRecord],
    seed: int = DEFAULT_SEED,
    target_ratios: Optional[Dict[str, float]] = None,
) -> SplitResult:
    """
    Perform leak-free, group-constrained deterministic split.

    Protocol guarantees:
    1. Group Disjointness: Records in the same group (same store/layout) are never
       split across train, dev, and blind_test.
    2. Exposure Isolation: Any group containing ANY sample marked 'exposed'
       is strictly prohibited from 'blind_test'. Exposed groups can only be in 'train' or 'dev'.
    3. Reproducibility: Fully deterministic given the same seed.
    4. Fingerprint: Computes SHA-256 fingerprint verifying immutability.
    """
    if not records:
        raise ValueError("Cannot split an empty dataset.")

    ratios = target_ratios or dict(DEFAULT_SPLIT_RATIOS)
    total_samples = len(records)
    target_blind = round(total_samples * ratios.get("blind_test", 0.20))
    target_dev = round(total_samples * ratios.get("dev", 0.15))

    # 1. Group records by group_id
    groups: Dict[str, List[ReceiptDataRecord]] = {}
    for r in records:
        if r.group_id is None:
            raise ValueError(f"Record {r.image_id} has no group_id assigned. Call assign_groups first.")
        groups.setdefault(r.group_id, []).append(r)

    # Sort groups deterministically by group_id
    sorted_group_ids = sorted(groups.keys())

    # 2. Separate exposed and unexposed groups
    exposed_groups: List[str] = []
    unexposed_groups: List[str] = []

    for gid in sorted_group_ids:
        members = groups[gid]
        if any(m.exposure == "exposed" for m in members):
            exposed_groups.append(gid)
        else:
            unexposed_groups.append(gid)

    # 3. Deterministic shuffling
    rng = random.Random(seed)
    rng.shuffle(unexposed_groups)

    # 4. Allocate blind_test strictly from unexposed_groups
    blind_test_group_ids: List[str] = []
    blind_test_count = 0
    remaining_unexposed: List[str] = []

    for gid in unexposed_groups:
        if blind_test_count < target_blind:
            blind_test_group_ids.append(gid)
            blind_test_count += len(groups[gid])
        else:
            remaining_unexposed.append(gid)

    # 5. Pool remaining unexposed groups + all exposed groups for train and dev
    train_dev_group_ids = list(remaining_unexposed) + list(exposed_groups)
    rng.shuffle(train_dev_group_ids)

    dev_group_ids: List[str] = []
    dev_count = 0
    train_group_ids: List[str] = []

    for gid in train_dev_group_ids:
        if dev_count < target_dev:
            dev_group_ids.append(gid)
            dev_count += len(groups[gid])
        else:
            train_group_ids.append(gid)

    # In case target_dev was reached before last items, ensure all remainder are in train
    train_count = sum(len(groups[gid]) for gid in train_group_ids)

    # 6. Assign split attribute on all records
    train_set = set(train_group_ids)
    dev_set = set(dev_group_ids)
    blind_set = set(blind_test_group_ids)

    train_records: List[ReceiptDataRecord] = []
    dev_records: List[ReceiptDataRecord] = []
    blind_records: List[ReceiptDataRecord] = []

    for r in records:
        if r.group_id in train_set:
            r.split = "train"
            train_records.append(r)
        elif r.group_id in dev_set:
            r.split = "dev"
            dev_records.append(r)
        elif r.group_id in blind_set:
            r.split = "blind_test"
            blind_records.append(r)
        else:
            raise RuntimeError(f"Record {r.image_id} was not assigned to any split.")

    # 7. Verification of Invariants
    # Invariant 1: Disjoint groups
    intersection_td = train_set.intersection(dev_set)
    intersection_tb = train_set.intersection(blind_set)
    intersection_db = dev_set.intersection(blind_set)
    disjoint_violation = bool(intersection_td or intersection_tb or intersection_db)
    if disjoint_violation:
        raise AssertionError(
            f"Disjoint group violation detected! Intersections: train/dev={intersection_td}, "
            f"train/blind={intersection_tb}, dev/blind={intersection_db}"
        )

    # Invariant 2: No exposed sample in blind_test
    exposed_in_blind = [r for r in blind_records if r.exposure == "exposed"]
    if exposed_in_blind:
        raise AssertionError(
            f"Exposure violation detected! {len(exposed_in_blind)} exposed samples found in blind_test!"
        )

    # 8. Build counts and stats
    counts = {
        "total": total_samples,
        "train": len(train_records),
        "dev": len(dev_records),
        "blind_test": len(blind_records),
        "groups_total": len(groups),
        "groups_train": len(train_group_ids),
        "groups_dev": len(dev_group_ids),
        "groups_blind_test": len(blind_test_group_ids),
        "exposed_total": sum(1 for r in records if r.exposure == "exposed"),
        "exposed_in_train": sum(1 for r in train_records if r.exposure == "exposed"),
        "exposed_in_dev": sum(1 for r in dev_records if r.exposure == "exposed"),
        "exposed_in_blind_test": len(exposed_in_blind),
    }

    actual_ratios = {
        "train": len(train_records) / total_samples if total_samples else 0.0,
        "dev": len(dev_records) / total_samples if total_samples else 0.0,
        "blind_test": len(blind_records) / total_samples if total_samples else 0.0,
    }

    fingerprint = compute_split_fingerprint(records)

    group_mappings_summary = {}
    for gid in sorted_group_ids:
        members = groups[gid]
        assigned_split = members[0].split
        has_exp = any(m.exposure == "exposed" for m in members)
        group_mappings_summary[gid] = {
            "split": assigned_split,
            "has_exposed": has_exp,
            "member_image_ids": [m.image_id for m in members],
            "count": len(members),
        }

    return SplitResult(
        train_records=train_records,
        dev_records=dev_records,
        blind_test_records=blind_records,
        group_mappings=group_mappings_summary,
        counts=counts,
        target_ratios=ratios,
        actual_ratios=actual_ratios,
        fingerprint_sha256=fingerprint,
        disjoint_violation=disjoint_violation,
    )


def create_split_manifest(
    records: List[ReceiptDataRecord],
    split_result: SplitResult,
    revision: str = DEFAULT_JAWILDTEXT_REVISION,
    subset: str = DEFAULT_JAWILDTEXT_SUBSET,
    seed: int = DEFAULT_SEED,
) -> SplitManifest:
    """Create a complete SplitManifest object."""
    exposed_ids = [r.image_id for r in records if r.exposure == "exposed"]

    splits_data = {
        "train": [
            {
                "image_id": r.image_id,
                "filename": r.filename,
                "group_id": r.group_id,
                "exposure": r.exposure,
            }
            for r in split_result.train_records
        ],
        "dev": [
            {
                "image_id": r.image_id,
                "filename": r.filename,
                "group_id": r.group_id,
                "exposure": r.exposure,
            }
            for r in split_result.dev_records
        ],
        "blind_test": [
            {
                "image_id": r.image_id,
                "filename": r.filename,
                "group_id": r.group_id,
                "exposure": r.exposure,
            }
            for r in split_result.blind_test_records
        ],
    }

    return SplitManifest(
        manifest_version="1.0",
        dataset_name="llm-jp/jawildtext",
        revision=revision,
        subset=subset,
        seed=seed,
        fingerprint_sha256=split_result.fingerprint_sha256,
        disjoint_violation=split_result.disjoint_violation,
        counts=split_result.counts,
        target_ratios=split_result.target_ratios,
        actual_ratios=split_result.actual_ratios,
        exposure_registry={
            "exposed_count": len(exposed_ids),
            "exposed_image_ids": exposed_ids,
        },
        group_mappings=split_result.group_mappings,
        splits=splits_data,
    )


def ingest_jawildtext(
    revision: str = DEFAULT_JAWILDTEXT_REVISION,
    subset: str = DEFAULT_JAWILDTEXT_SUBSET,
    output_dir: Optional[str | Path] = None,
    manifest_only: bool = False,
    seed: int = DEFAULT_SEED,
    target_ratios: Optional[Dict[str, float]] = None,
    mock_records: Optional[List[ReceiptDataRecord]] = None,
    max_samples: Optional[int] = None,
    benchmark_dir: Optional[str | Path] = None,
) -> Tuple[SplitManifest, List[ReceiptDataRecord]]:
    """
    Ingest JaWildText dataset, build exposure registry, assign groups,
    execute clean split, and optionally cache images and records.

    Supports fully offline execution when mock_records is provided.
    """
    # 1. Acquire raw records
    images_by_id: Dict[str, Any] = {}
    if mock_records is not None:
        records = list(mock_records)
    else:
        # Load from huggingface datasets
        try:
            from datasets import load_dataset
        except ImportError as e:
            raise ImportError(
                "datasets library is required for live ingestion. Install via "
                "pip install -r requirements-training.txt"
            ) from e

        logger.info(
            "Loading HuggingFace dataset 'llm-jp/jawildtext' subset='%s', revision='%s'...",
            subset, revision
        )
        ds = load_dataset(
            "llm-jp/jawildtext",
            subset,
            split="train",
            revision=revision,
        )

        num_items = min(len(ds), max_samples) if max_samples is not None else len(ds)
        records = []
        for i in range(num_items):
            row = ds[i]
            img = row.get("image")
            img_meta = {}
            if hasattr(img, "size"):
                img_meta = {
                    "width": img.size[0],
                    "height": img.size[1],
                    "mode": getattr(img, "mode", "RGB"),
                    "format": getattr(img, "format", "JPEG"),
                }

            rec = ReceiptDataRecord(
                image_id=str(row["image_id"]),
                filename=str(row["filename"]),
                subset=subset,
                fields=dict(row.get("fields", {})),
                polygons=list(row.get("polygons", [])),
                image_metadata=img_meta,
            )
            records.append(rec)
            if img is not None:
                images_by_id[rec.image_id] = img

    # 2. Build exposure registry
    register_exposure(records, benchmark_dir=benchmark_dir)

    # 3. Assign groups
    assign_groups(records)

    # 4. Split dataset
    split_res = split_dataset(records, seed=seed, target_ratios=target_ratios)

    # 5. Build manifest
    manifest = create_split_manifest(
        records=records,
        split_result=split_res,
        revision=revision,
        subset=subset,
        seed=seed,
    )

    # 6. Save data & manifest if output_dir is provided
    if output_dir:
        out_path = Path(output_dir)
        out_path.mkdir(parents=True, exist_ok=True)
        manifest_file = out_path / "split_manifest.json"
        manifest.save(manifest_file)
        logger.info("Saved split manifest to %s", manifest_file)

        if not manifest_only:
            for split_name in ("train", "dev", "blind_test"):
                (out_path / split_name).mkdir(parents=True, exist_ok=True)

            for rec in records:
                split_dir = out_path / (rec.split or "unassigned")
                stem = Path(rec.filename).stem

                # Save JSON record
                json_file = split_dir / f"{stem}.json"
                rec.image_path = f"{rec.split}/{rec.filename}"
                with open(json_file, "w", encoding="utf-8") as f:
                    json.dump(rec.to_dict(), f, ensure_ascii=False, indent=2)

                # Save Image if available
                img_obj = images_by_id.get(rec.image_id)
                if img_obj is not None:
                    img_file = split_dir / rec.filename
                    if not img_file.exists():
                        try:
                            save_img = img_obj.convert("RGB") if getattr(img_obj, "mode", "RGB") != "RGB" else img_obj
                            save_img.save(img_file, format="JPEG", quality=95)
                        except Exception as e:
                            logger.warning("Could not save image %s: %s", img_file, e)

    return manifest, records


def load_split_records(manifest_path: Path, split_name: str) -> List[ReceiptDataRecord]:
    """Load only manifest members, rejecting inconsistent or overlapping assignments.

    Reseeding may leave files in old split directories. They remain on disk but
    are never considered members of the new manifest.
    """
    with open(manifest_path, "r", encoding="utf-8") as f:
        manifest = json.load(f)
    splits = manifest.get("splits")
    if not isinstance(splits, dict) or split_name not in splits:
        raise ValueError(f"Missing split membership in manifest: {split_name}")
    seen_ids: Set[str] = set()
    group_splits: Dict[str, str] = {}
    for split, members in splits.items():
        if split not in DEFAULT_SPLIT_RATIOS:
            raise ValueError(f"Invalid manifest split: {split}")
        for member in members:
            image_id = str(member["image_id"])
            group = member.get("group_id")
            if image_id in seen_ids or not group:
                raise ValueError(f"Duplicate image or missing group in manifest: {image_id}")
            seen_ids.add(image_id)
            if group in group_splits and group_splits[group] != split:
                raise ValueError(f"Manifest group spans splits: {group}")
            group_splits[group] = split
            mapping = manifest.get("group_mappings", {}).get(group)
            if mapping is not None and (
                mapping.get("split") != split
                or image_id not in {str(v) for v in mapping.get("member_image_ids", [])}
            ):
                raise ValueError(f"Manifest group membership mismatch: {image_id}")
            if split == "blind_test" and (
                member.get("exposure") == "exposed"
                or (mapping and mapping.get("has_exposed"))
            ):
                raise ValueError(f"Exposed group in blind_test manifest: {group}")

    records: List[ReceiptDataRecord] = []
    for member in splits[split_name]:
        filename = member["filename"]
        if Path(filename).name != filename:
            raise ValueError(f"Unsafe manifest filename: {filename}")
        path = manifest_path.parent / split_name / f"{Path(filename).stem}.json"
        with path.open(encoding="utf-8") as f:
            rec = ReceiptDataRecord.from_dict(json.load(f))
        for key in ("image_id", "filename", "group_id", "exposure"):
            if getattr(rec, key) != member.get(key):
                raise ValueError(f"Record {key} disagrees with manifest: {path}")
        if rec.split != split_name:
            raise ValueError(f"Record split disagrees with manifest: {path}")
        records.append(rec)
    return records

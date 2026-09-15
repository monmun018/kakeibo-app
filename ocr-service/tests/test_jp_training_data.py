"""
Test suite for Japanese receipt dataset preparation, exposure registry, and split protocol (Task 2).

Validates:
1. Full structure preservation: all polygon IDs, coordinates, and raw field values are retained.
2. Anti-leakage: ground truth never contains synthetic 'currency' (e.g. 'currency: JPY').
3. Exposure registry: 200 benchmark/exploratory samples are identified and tracked.
4. Clean group-disjoint split: zero intersection between train, dev, and blind_test groups.
5. Exposure isolation: no exposed group or sample is ever placed in blind_test.
6. Deterministic replay: split fingerprints are identical across runs with identical seed.
7. Annotation isolation: to_unlabeled_ocr_input strips all GT annotations.
8. Training augmentations: strictly restricted to train split.
"""

from pathlib import Path
import pytest
from typing import Any, Dict, List

from training.data import (
    DEFAULT_SEED,
    EXPOSED_BENCHMARK_200_IMAGE_IDS,
    ReceiptDataRecord,
    SplitManifest,
    apply_training_augmentation,
    assign_groups,
    compute_split_fingerprint,
    register_exposure,
    split_dataset,
    to_unlabeled_ocr_input,
    validate_record,
)


def _make_mock_record(
    image_id: str,
    store_name: str = "Test Store",
    store_address: str = "Tokyo",
    total_amount: str = "1200",
    date_val: str = "2026-09-01",
    num_polygons: int = 5,
) -> ReceiptDataRecord:
    polygons = [
        {
            "polygon_id": f"p_{i}",
            "polygon": [[10, 10 + i * 20], [100, 10 + i * 20], [100, 25 + i * 20], [10, 25 + i * 20]],
            "text": f"Line {i} content",
            "direction": "horizontal",
        }
        for i in range(num_polygons)
    ]
    fields = {
        "store_name": {"value": store_name, "polygon_ids": ["p_0"]},
        "store_address": {"value": store_address, "polygon_ids": ["p_1"]},
        "total_amount": {"value": total_amount, "polygon_ids": ["p_2"]},
        "date": {"value": date_val, "polygon_ids": ["p_3"]},
    }
    return ReceiptDataRecord(
        image_id=image_id,
        filename=f"{image_id}.jpg",
        subset="receipt_kie",
        fields=fields,
        polygons=polygons,
        image_metadata={"width": 800, "height": 1200, "format": "JPEG"},
    )


def test_structure_preservation_and_polygon_ids() -> None:
    rec = _make_mock_record("sample_001", num_polygons=8)
    assert rec.image_id == "sample_001"
    assert len(rec.polygons) == 8
    for i, poly in enumerate(rec.polygons):
        assert poly["polygon_id"] == f"p_{i}"
        assert len(poly["polygon"]) == 4
        assert poly["text"] == f"Line {i} content"
    assert rec.fields["store_name"]["value"] == "Test Store"
    assert rec.fields["store_name"]["polygon_ids"] == ["p_0"]


def test_no_synthetic_currency_ground_truth_enforced() -> None:
    # Creating record with valid fields without currency must pass
    rec = _make_mock_record("sample_ok")
    assert "currency" not in rec.fields

    # Attempting to inject synthetic currency into ground truth fields MUST raise ValueError
    with pytest.raises(ValueError, match="Violation of dataset protocol: 'currency' field was found"):
        ReceiptDataRecord(
            image_id="sample_leak",
            filename="leak.jpg",
            fields={"currency": "JPY", "total_amount": "1000"},
            polygons=[],
        )


def test_unlabeled_ocr_input_strips_all_annotations() -> None:
    rec = _make_mock_record("sample_kie", store_name="FamilyMart", total_amount="1500")
    rec.ocr_document = {
        "width": 800, "height": 1200,
        "polygons": [{"polygon_id": "ocr-0", "text": "Recognized content",
                      "box_1000": [10, 10, 30, 100], "confidence": None}],
    }
    unlabeled = to_unlabeled_ocr_input(rec)

    # Must retain OCR geometric/textual features
    assert unlabeled["image_id"] == "sample_kie"
    assert len(unlabeled["polygons"]) == 1
    assert unlabeled["polygons"][0]["polygon_id"] == "ocr-0"
    assert unlabeled["polygons"][0]["text"] == "Recognized content"

    # Must NOT contain any field annotations or targets
    assert "fields" not in unlabeled
    assert "store_name" not in unlabeled
    assert "total_amount" not in unlabeled
    assert "labels" not in unlabeled


def test_augmentation_restricted_to_train_split() -> None:
    train_rec = _make_mock_record("train_01")
    train_rec.split = "train"
    # Succeeded for train
    augmented = apply_training_augmentation(train_rec)
    assert augmented.image_id == "train_01"

    # Dev and blind_test must be rejected
    dev_rec = _make_mock_record("dev_01")
    dev_rec.split = "dev"
    with pytest.raises(ValueError, match="Data leakage protection violation"):
        apply_training_augmentation(dev_rec)

    test_rec = _make_mock_record("test_01")
    test_rec.split = "blind_test"
    with pytest.raises(ValueError, match="Data leakage protection violation"):
        apply_training_augmentation(test_rec)


def test_exposure_registry_marks_benchmark_samples() -> None:
    records = [
        _make_mock_record("1"),
        _make_mock_record("2"),
        _make_mock_record("99999"),  # unexposed
    ]
    exposed_set = register_exposure(records, benchmark_ids={"1", "2"})
    assert "1" in exposed_set
    assert "2" in exposed_set
    assert records[0].exposure == "exposed"
    assert records[1].exposure == "exposed"
    assert records[2].exposure == "unexposed"


def test_group_clustering_groups_by_store_and_address() -> None:
    records = [
        _make_mock_record("101", store_name="Lawson Shibuya", store_address="Tokyo Shibuya 1-1"),
        _make_mock_record("102", store_name="Lawson Shibuya", store_address="Tokyo Shibuya 1-1"),
        _make_mock_record("103", store_name="7-Eleven Shinjuku", store_address="Tokyo Shinjuku 2-2"),
    ]
    groups = assign_groups(records)
    # 101 and 102 should share the same group_id
    assert records[0].group_id == records[1].group_id
    assert records[0].group_id != records[2].group_id
    assert len(groups) == 2


def test_clean_split_group_disjoint_and_exposure_isolated() -> None:
    # Build 50 mock records across 10 stores
    records = []
    for s_idx in range(10):
        store_name = f"Chain Store {s_idx}"
        addr = f"City Address {s_idx}"
        for i_idx in range(5):
            img_id = str(s_idx * 10 + i_idx + 1)
            records.append(_make_mock_record(img_id, store_name=store_name, store_address=addr))

    assign_groups(records)
    # Expose samples belonging to Chain Store 0 and Chain Store 1 (img_ids 1..5 and 11..15)
    exposed_ids = {"1", "2", "3", "11", "12"}
    register_exposure(records, benchmark_ids=exposed_ids)

    result = split_dataset(records, seed=42)

    assert result.disjoint_violation is False
    train_groups = {r.group_id for r in result.train_records}
    dev_groups = {r.group_id for r in result.dev_records}
    test_groups = {r.group_id for r in result.blind_test_records}

    # Zero intersection between splits
    assert train_groups.isdisjoint(dev_groups)
    assert train_groups.isdisjoint(test_groups)
    assert dev_groups.isdisjoint(test_groups)

    # CRITICAL: No exposed group or sample in blind_test
    for r in result.blind_test_records:
        assert r.exposure == "unexposed", f"Exposed record {r.image_id} found in blind_test!"
        assert r.image_id not in exposed_ids


def test_split_determinism_and_fingerprint() -> None:
    records_run1 = [_make_mock_record(str(i), store_name=f"Store {i % 4}") for i in range(20)]
    assign_groups(records_run1)
    register_exposure(records_run1, benchmark_ids={"1", "2"})
    res1 = split_dataset(records_run1, seed=1234)

    records_run2 = [_make_mock_record(str(i), store_name=f"Store {i % 4}") for i in range(20)]
    assign_groups(records_run2)
    register_exposure(records_run2, benchmark_ids={"1", "2"})
    res2 = split_dataset(records_run2, seed=1234)

    assert res1.fingerprint_sha256 == res2.fingerprint_sha256
    assert [r.image_id for r in res1.train_records] == [r.image_id for r in res2.train_records]
    assert [r.image_id for r in res1.dev_records] == [r.image_id for r in res2.dev_records]
    assert [r.image_id for r in res1.blind_test_records] == [r.image_id for r in res2.blind_test_records]

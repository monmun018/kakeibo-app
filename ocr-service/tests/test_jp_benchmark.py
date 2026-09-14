"""
Test suite for JP Benchmark evaluation, OCR caching, and error classification taxonomy (Task 3).
"""

from pathlib import Path
import pytest
from typing import Any, Dict

from app.metrics import ExtractionErrorType, compute_field_accuracy, compute_cer
from training.ocr_cache import OcrCache, OcrCacheEntry, compute_image_sha256


def test_ocr_cache_stores_and_retrieves_entries(tmp_path: Path) -> None:
    cache_file = tmp_path / "test_cache.jsonl"
    cache = OcrCache(cache_file=cache_file)

    entry = OcrCacheEntry(
        image_id="receipt_001",
        image_sha256="abcdef1234567890",
        ocr_engine="ppocr",
        model_names=["PP-OCRv6_small_det", "PP-OCRv6_small_rec"],
        device="gpu",
        polygons=[
            {
                "polygon_id": "p_0",
                "polygon": [[10, 10], [100, 10], [100, 30], [10, 30]],
                "text": "セブン-イレブン",
                "confidence": 0.985,
            },
            {
                "polygon_id": "p_1",
                "polygon": [[10, 50], [100, 50], [100, 70], [10, 70]],
                "text": "合計 ¥1,343",
                "confidence": None,  # Invariant: missing confidence preserved as None
            },
        ],
        raw_text="セブン-イレブン\n合計 ¥1,343",
        latency_ms=85.4,
    )

    cache.put(entry)
    assert len(cache) == 1
    assert cache.contains("abcdef1234567890") is True

    # Check query by sha and by id
    by_sha = cache.get_by_sha("abcdef1234567890")
    assert by_sha is not None
    assert by_sha.image_id == "receipt_001"
    # Ensure missing confidence was NOT faked as 1.0
    assert by_sha.polygons[1]["confidence"] is None

    by_id = cache.get_by_id("receipt_001")
    assert by_id is not None
    assert by_id.image_sha256 == "abcdef1234567890"

    # Save to disk and reload
    cache.save()
    assert cache_file.exists()

    cache_reloaded = OcrCache(cache_file=cache_file)
    assert len(cache_reloaded) == 1
    reloaded_entry = cache_reloaded.get_by_id("receipt_001")
    assert reloaded_entry is not None
    assert reloaded_entry.polygons[0]["text"] == "セブン-イレブン"
    assert reloaded_entry.polygons[1]["confidence"] is None


def test_extraction_error_taxonomy_values() -> None:
    # Verify taxonomy includes all error classes
    assert ExtractionErrorType.OCR_MISS.value == "OCR_MISS"
    assert ExtractionErrorType.CANDIDATE_MISS.value == "CANDIDATE_MISS"
    assert ExtractionErrorType.RANKING_MISS.value == "RANKING_MISS"
    assert ExtractionErrorType.NORMALIZATION_ERROR.value == "NORMALIZATION_ERROR"
    assert ExtractionErrorType.EVIDENCE_ERROR.value == "EVIDENCE_ERROR"
    assert ExtractionErrorType.TIMEOUT.value == "TIMEOUT"
    assert ExtractionErrorType.ENGINE_FAILURE.value == "ENGINE_FAILURE"


def test_compute_image_sha256() -> None:
    data = b"sample_receipt_image_bytes"
    digest = compute_image_sha256(data)
    assert isinstance(digest, str)
    assert len(digest) == 64

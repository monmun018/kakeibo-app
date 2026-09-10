import pytest
from app.metrics import compute_field_accuracy, compute_total_discrepancy

def test_compute_field_accuracy():
    ground_truth = {"merchant": "Lawson", "currency": "JPY", "total": "1500"}
    predictions = {"merchant": "Lawson", "currency": "JPY", "total": "1500"}
    acc = compute_field_accuracy(ground_truth, predictions)
    assert acc["exact_match_ratio"] == 1.0

def test_compute_total_discrepancy():
    diff = compute_total_discrepancy(expected="1500", actual="1400")
    assert diff["discrepancy_amount"] == 100.0
    assert diff["is_exact_match"] is False


def test_compute_field_accuracy_empty_keys():
    acc = compute_field_accuracy({}, {})
    assert acc["exact_match_ratio"] == 0.0
    assert acc["total_fields"] == 0


def test_benchmark_get_adapter_resolution():
    from app.benchmark import _get_adapter
    ppocr = _get_adapter("ppocr")
    assert ppocr is not None
    assert type(ppocr).__name__ == "PpocrAdapter"

    paddle_vl = _get_adapter("paddleocr_vl")
    assert paddle_vl is not None
    assert type(paddle_vl).__name__ == "PaddleOcrVlAdapter"

    gemini_vlm = _get_adapter("gemini_vlm")
    assert gemini_vlm is not None
    assert type(gemini_vlm).__name__ == "GeminiVlmAdapter"

    gemini = _get_adapter("gemini")
    assert gemini is not None
    assert type(gemini).__name__ == "GeminiVlmAdapter"


def test_benchmark_empty_dataset(tmp_path):
    from app.benchmark import run_benchmark
    res = run_benchmark(str(tmp_path), engine="ppocr")
    assert res["total_samples"] == 0
    assert res["attempted_samples"] == 0
    assert res["succeeded_samples"] == 0
    assert res["failed_samples"] == 0
    assert res["skipped_samples"] == 0
    assert res["mean_exact_match"] == 0.0
    assert res["status"] == "NO_SAMPLES"


def test_benchmark_sample_categorization_and_latency(tmp_path):
    import json
    from unittest.mock import MagicMock
    from app.adapters.base import DocumentExtractionResult
    from app.benchmark import run_benchmark

    # Sample 1: Has image, succeeds
    s1_json = tmp_path / "sample1.json"
    s1_json.write_text(json.dumps({"merchant": "Store A", "total": "100"}), encoding="utf-8")
    s1_img = tmp_path / "sample1.jpg"
    s1_img.write_bytes(b"image_bytes_1")

    # Sample 2: Has image, fails extraction
    s2_json = tmp_path / "sample2.json"
    s2_json.write_text(json.dumps({"merchant": "Store B", "total": "200"}), encoding="utf-8")
    s2_img = tmp_path / "sample2.jpg"
    s2_img.write_bytes(b"image_bytes_2")

    # Sample 3: Missing image (skipped)
    s3_json = tmp_path / "sample3.json"
    s3_json.write_text(json.dumps({"merchant": "Store C", "total": "300"}), encoding="utf-8")

    mock_adapter = MagicMock()
    def fake_extract(image_bytes):
        if image_bytes == b"image_bytes_1":
            return DocumentExtractionResult(
                merchant_name="Store A",
                transaction_date=None,
                currency="JPY",
                total_amount=100.0,
                items=[],
                evidence=[],
                raw_text="Store A 100",
            )
        raise RuntimeError("Inference boom")

    mock_adapter.extract.side_effect = fake_extract

    res = run_benchmark(str(tmp_path), engine="mock", adapter=mock_adapter)

    assert res["total_samples"] == 3
    assert res["attempted_samples"] == 2
    assert res["succeeded_samples"] == 1
    assert res["failed_samples"] == 1
    assert res["skipped_samples"] == 1
    assert res["status"] == "COMPLETED"
    # Latency computed only for 1 succeeded sample
    assert res["latency_p50_ms"] > 0.0
    assert res["latency_p95_ms"] > 0.0
    assert res["mean_latency_ms"] > 0.0


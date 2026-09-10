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
    assert res["mean_exact_match"] == 0.0
    assert res["status"] == "NO_SAMPLES"


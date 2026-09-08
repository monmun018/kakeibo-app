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

import pytest
from app.metrics import compute_field_accuracy, compute_total_discrepancy

def test_compute_field_accuracy():
    ground_truth = {"merchant": "Lawson", "currency": "JPY", "total": "1500"}
    predictions = {"merchant": "Lawson", "currency": "JPY", "total": "1500"}
    acc = compute_field_accuracy(ground_truth, predictions)
    assert acc["exact_match_ratio"] == 1.0


def test_monetary_decimal_equivalence_regression():
    # 1343 == 1343.0 and formatting characters
    gt = {"total": "1343"}
    pred = {"total": "1343.0"}
    acc = compute_field_accuracy(gt, pred)
    assert acc["exact_match_ratio"] == 1.0
    assert acc["field_details"]["total"] is True

    # Comma and yen sign handled
    gt2 = {"total": "¥ 1,343"}
    pred2 = {"total": "1343"}
    assert compute_field_accuracy(gt2, pred2)["exact_match_ratio"] == 1.0


def test_missing_is_not_equal_to_zero_regression():
    # None (missing) must NEVER match 0
    gt = {"total": None}
    pred = {"total": "0"}
    acc = compute_field_accuracy(gt, pred)
    assert acc["exact_match_ratio"] == 0.0
    assert "total" in acc["unknown_gt_fields"]

    gt2 = {"total": "0"}
    pred2 = {"total": None}
    acc2 = compute_field_accuracy(gt2, pred2)
    assert acc2["exact_match_ratio"] == 0.0
    assert acc2["field_details"]["total"] is False


def test_iso_date_canonical_comparison():
    gt = {"date": "2026年9月14日"}
    pred = {"date": "2026-09-14"}
    acc = compute_field_accuracy(gt, pred)
    assert acc["exact_match_ratio"] == 1.0

    # Invalid calendar date rejects
    gt_inv = {"date": "2026-02-31"}
    pred_inv = {"date": "2026-02-31"}
    acc_inv = compute_field_accuracy(gt_inv, pred_inv)
    assert acc_inv["exact_match_ratio"] == 0.0


def test_merchant_nfkc_normalization():
    gt = {"merchant": "Ｓｅｖｅｎ－Ｅｌｅｖｅｎ  渋谷店"}
    pred = {"merchant": "seven-eleven 渋谷店"}
    acc = compute_field_accuracy(gt, pred)
    assert acc["exact_match_ratio"] == 1.0


def test_cer_uncapped_levenshtein():
    from app.metrics import compute_cer
    # Hypothesis is much longer than reference and totally wrong
    ref = "abc"
    hyp = "xyz12345"
    cer = compute_cer(ref, hyp)
    assert cer > 1.0  # Not truncated to 1.0


def test_compute_total_discrepancy():
    diff = compute_total_discrepancy(expected="1500", actual="1400")
    assert diff["discrepancy_amount"] == 100.0
    assert diff["is_exact_match"] is False

    # Discrepancy with None
    diff_none = compute_total_discrepancy(expected=None, actual="100")
    assert diff_none["discrepancy_amount"] is None
    assert diff_none["is_exact_match"] is False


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


def test_benchmark_engine_unavailable_status(tmp_path):
    import json
    from unittest.mock import MagicMock
    from app.benchmark import run_benchmark

    s_json = tmp_path / "sample.json"
    s_json.write_text(json.dumps({"merchant": "Lawson", "total": "500"}), encoding="utf-8")
    s_img = tmp_path / "sample.jpg"
    s_img.write_bytes(b"dummy_image_data")

    mock_adapter = MagicMock()
    mock_adapter.is_available = False

    res = run_benchmark(str(tmp_path), engine="paddleocr_vl", adapter=mock_adapter)
    assert res["total_samples"] == 1
    assert res["attempted_samples"] == 0
    assert res["succeeded_samples"] == 0
    assert res["failed_samples"] == 0
    assert res["skipped_samples"] == 1
    assert res["status"] == "ENGINE_UNAVAILABLE"


def test_benchmark_engine_unavailable_from_warnings(tmp_path):
    import json
    from unittest.mock import MagicMock
    from app.adapters.base import DocumentExtractionResult
    from app.benchmark import run_benchmark

    s_json = tmp_path / "sample.json"
    s_json.write_text(json.dumps({"merchant": "Lawson", "total": "500"}), encoding="utf-8")
    s_img = tmp_path / "sample.jpg"
    s_img.write_bytes(b"dummy_image_data")

    mock_adapter = MagicMock()
    mock_adapter.is_available = True
    mock_adapter.extract.return_value = DocumentExtractionResult(
        merchant_name=None,
        warnings=["PaddleOCR-VL engine is UNAVAILABLE: Model weights not configured."],
    )

    res = run_benchmark(str(tmp_path), engine="paddleocr_vl", adapter=mock_adapter)
    assert res["total_samples"] == 1
    assert res["attempted_samples"] == 0
    assert res["succeeded_samples"] == 0
    assert res["failed_samples"] == 0
    assert res["skipped_samples"] == 1
    assert res["status"] == "ENGINE_UNAVAILABLE"


def test_benchmark_all_inference_failed(tmp_path):
    import json
    from unittest.mock import MagicMock
    from app.benchmark import run_benchmark

    s_json = tmp_path / "sample.json"
    s_json.write_text(json.dumps({"merchant": "Lawson", "total": "500"}), encoding="utf-8")
    s_img = tmp_path / "sample.jpg"
    s_img.write_bytes(b"dummy_image_data")

    mock_adapter = MagicMock()
    mock_adapter.is_available = True
    mock_adapter.extract.side_effect = RuntimeError("Fatal GPU crash")

    res = run_benchmark(str(tmp_path), engine="ppocr", adapter=mock_adapter)
    assert res["total_samples"] == 1
    assert res["attempted_samples"] == 1
    assert res["succeeded_samples"] == 0
    assert res["failed_samples"] == 1
    assert res["skipped_samples"] == 0
    assert res["status"] == "ALL_FAILED"


def test_adapter_is_available_property():
    from app.adapters.ppocr_adapter import PpocrAdapter
    from app.adapters.paddleocr_vl_adapter import PaddleOcrVlAdapter
    from app.adapters.gemini_vlm_adapter import GeminiVlmAdapter

    ppocr = PpocrAdapter(paddle_ocr_engine=None)
    assert ppocr.is_available is False

    pad_vl = PaddleOcrVlAdapter(model_path=None)
    assert pad_vl.is_available is False

    gemini = GeminiVlmAdapter(api_key=None)
    assert gemini.is_available is False


def test_benchmark_adapter_returns_failed_status(tmp_path):
    import json
    from unittest.mock import MagicMock
    from app.adapters.base import DocumentExtractionResult
    from app.benchmark import run_benchmark

    s_json = tmp_path / "sample.json"
    s_json.write_text(json.dumps({"merchant": "Lawson", "total": "500"}), encoding="utf-8")
    s_img = tmp_path / "sample.jpg"
    s_img.write_bytes(b"dummy_image_data")

    mock_adapter = MagicMock()
    mock_adapter.is_available = True
    mock_adapter.extract.return_value = DocumentExtractionResult(
        status="FAILED",
        error_message="OCR engine error: out of memory",
        warnings=["OCR engine error: out of memory"],
    )

    res = run_benchmark(str(tmp_path), engine="ppocr", adapter=mock_adapter)
    assert res["total_samples"] == 1
    assert res["attempted_samples"] == 1
    assert res["succeeded_samples"] == 0
    assert res["failed_samples"] == 1
    assert res["skipped_samples"] == 0
    assert res["latency_p50_ms"] == 0.0
    assert res["status"] == "ALL_FAILED"


def test_benchmark_failed_and_timeout_included_in_field_counts(tmp_path):
    import json
    from unittest.mock import MagicMock
    from app.benchmark import run_benchmark

    # Create 2 samples with total_amount and merchant_name
    s1_json = tmp_path / "sample1.json"
    s1_json.write_text(json.dumps({"merchant_name": "Store A", "total_amount": "1000"}), encoding="utf-8")
    s1_img = tmp_path / "sample1.jpg"
    s1_img.write_bytes(b"img1")

    s2_json = tmp_path / "sample2.json"
    s2_json.write_text(json.dumps({"merchant_name": "Store B", "total_amount": "2000"}), encoding="utf-8")
    s2_img = tmp_path / "sample2.jpg"
    s2_img.write_bytes(b"img2")

    mock_adapter = MagicMock()
    mock_adapter.is_available = True
    # Sample 1 succeeds, Sample 2 throws exception (failure/timeout)
    def fake_extract(image_bytes):
        from app.adapters.base import DocumentExtractionResult
        if image_bytes == b"img1":
            return DocumentExtractionResult(
                merchant_name="Store A",
                total_amount=1000.0,
                raw_text="Store A 1000",
            )
        raise TimeoutError("OCR execution timed out")

    mock_adapter.extract.side_effect = fake_extract

    res = run_benchmark(str(tmp_path), engine="ppocr", adapter=mock_adapter)
    assert res["attempted_samples"] == 2
    assert res["succeeded_samples"] == 1
    assert res["failed_samples"] == 1

    # Invariant: Failed/timed out sample MUST be counted in denominator for present fields
    assert res["field_counts"]["total_amount"] == 2
    assert res["field_counts"]["merchant_name"] == 2
    # 1 matched out of 2 attempted -> 50%
    assert res["field_accuracy"]["total_amount"] == 0.5
    assert res["field_accuracy"]["merchant_name"] == 0.5
    assert res["error_breakdown"]["total_amount"]["ENGINE_FAILURE"] == 1


def test_classify_extraction_error_breakdown():
    from app.metrics import ExtractionErrorType, classify_extraction_error

    # Timeout
    assert classify_extraction_error("total", "1000", None, is_timeout=True) == ExtractionErrorType.TIMEOUT

    # OCR Miss: target text not anywhere in raw OCR
    assert classify_extraction_error(
        "merchant_name", "セブンイレブン", None, raw_ocr_text="ローソン 新宿店"
    ) == ExtractionErrorType.OCR_MISS

    # Candidate Miss: OCR read the text, but candidates did not include it
    assert classify_extraction_error(
        "total_amount", "1500", "1200", raw_ocr_text="合計 1500 小計 1200", candidates=["1200", "300"]
    ) == ExtractionErrorType.CANDIDATE_MISS

    # Ranking Miss: Candidate included it, but prediction chose wrong candidate
    assert classify_extraction_error(
        "total_amount", "1500", "1200", raw_ocr_text="合計 1500 小計 1200", candidates=["1500", "1200"]
    ) == ExtractionErrorType.RANKING_MISS

    # Normalization Error: wrong format extracted
    assert classify_extraction_error(
        "total_amount", "1500", "invalid_amount", raw_ocr_text="合計 1500"
    ) == ExtractionErrorType.NORMALIZATION_ERROR


def test_ocr_cache_compound_keying(tmp_path):
    from training.ocr_cache import OcrCache, OcrCacheEntry

    cache = OcrCache(cache_file=tmp_path / "cache.jsonl")
    entry_v1 = OcrCacheEntry(
        image_id="img1",
        image_sha256="hash123",
        ocr_engine="ppocr",
        model_names=["PP-OCRv6_small_det"],
        device="gpu",
        polygons=[],
        raw_text="text v1",
        latency_ms=10.0,
        preprocessing_version="v1",
    )
    entry_v2 = OcrCacheEntry(
        image_id="img1",
        image_sha256="hash123",
        ocr_engine="ppocr",
        model_names=["PP-OCRv6_small_det"],
        device="gpu",
        polygons=[],
        raw_text="text v2",
        latency_ms=12.0,
        preprocessing_version="v2",
    )
    cache.put(entry_v1)
    cache.put(entry_v2)

    # Distinguishes v1 from v2
    assert cache.get("hash123", "ppocr", "v1").raw_text == "text v1"
    assert cache.get("hash123", "ppocr", "v2").raw_text == "text v2"
    # Unknown engine returns None
    assert cache.get("hash123", "other_engine", "v1") is None




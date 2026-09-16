import pytest
from app.adapters.base import DocumentExtractionResult, BoundingBox

def test_document_extraction_result_normalization():
    box = BoundingBox(ymin=100, xmin=200, ymax=150, xmax=600)
    assert box.to_normalized_dict() == {"ymin": 100, "xmin": 200, "ymax": 150, "xmax": 600}

    result = DocumentExtractionResult(
        merchant_name="FamilyMart",
        transaction_date="2026-09-07",
        currency="JPY",
        total_amount="850.00",
        items=[],
        evidence=[],
        warnings=[]
    )
    assert result.total_amount == "850.00"


def test_ppocr_adapter_nullable_currency():
    from app.adapters.ppocr_adapter import PpocrAdapter, PpOcrAdapter
    assert PpocrAdapter is PpOcrAdapter

    adapter = PpocrAdapter(paddle_ocr_engine=None)
    # Empty/dummy image bytes (no text detected by dummy engine)
    res = adapter.extract(b"")
    assert res.currency is None
    assert res.engine == "ppocr"


def test_paddleocr_vl_adapter_unconfigured():
    from app.adapters.paddleocr_vl_adapter import PaddleOcrVlAdapter
    adapter = PaddleOcrVlAdapter(model_path=None)
    res = adapter.extract(b"")
    assert res.currency is None
    assert any("UNAVAILABLE" in w for w in res.warnings)


def test_gemini_vlm_adapter_unconfigured():
    from app.adapters.gemini_vlm_adapter import GeminiVlmAdapter
    adapter = GeminiVlmAdapter(api_key=None)
    res = adapter.extract(b"")
    assert res.currency is None
    assert any("API key not configured" in w for w in res.warnings)


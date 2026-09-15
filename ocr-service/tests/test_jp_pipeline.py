"""Tests for FastAPI jp-receipt-v1 pipeline integration, Schema v2 contracts, and safety invariants."""

import base64
import io
import pytest
from unittest.mock import MagicMock, patch
from fastapi.testclient import TestClient
from PIL import Image

from app.main import app, get_document_pipeline
from app.jp_kie.contracts import OcrDocument, OcrPolygon
from app.jp_kie.extractor import JpReceiptExtractor
from app.pipeline import DocumentPipeline
from app.schemas import ExtractionStatus, ProcessRequest, ProcessResponse, ProcessResponseV2

client = TestClient(app)


def create_mock_image_base64() -> str:
    img = Image.new("RGB", (300, 500), color=(255, 255, 255))
    buf = io.BytesIO()
    img.save(buf, format="JPEG")
    return base64.b64encode(buf.getvalue()).decode("utf-8")


@pytest.fixture(autouse=True)
def restore_pipeline_state():
    """Prevent test state pollution by restoring DocumentPipeline internal state after each test."""
    pipeline = get_document_pipeline()
    orig_ppocr_engine = getattr(pipeline._ppocr, "_engine", None)
    orig_jp_extractor = pipeline._jp_extractor
    # Exercise orchestration with a deliberate deterministic test extractor;
    # production must still reject absent artifacts (covered separately below).
    pipeline._jp_extractor = JpReceiptExtractor(allow_unweighted=True)
    yield
    pipeline._ppocr._engine = orig_ppocr_engine
    pipeline._jp_extractor = orig_jp_extractor


def test_jp_pipeline_successful_extraction_v2():
    """Valid Japanese receipt with profile='jp-receipt-v1' produces validated Schema v2 response."""
    pipeline = get_document_pipeline()
    mock_engine = MagicMock()
    mock_engine.ocr.return_value = [
        [
            [[[10, 10], [200, 10], [200, 40], [10, 40]], ("セブン-イレブン 渋谷店", 0.98)],
            [[[10, 50], [200, 50], [200, 80], [10, 80]], ("2023年10月15日 12:30", 0.96)],
            [[[10, 90], [200, 90], [200, 120], [10, 120]], ("合計 ¥1,540", 0.99)],
        ]
    ]
    pipeline._ppocr._engine = mock_engine

    req_payload = {
        "imageBase64": create_mock_image_base64(),
        "profile": "jp-receipt-v1",
        "engine": "ppocr",
        "pageNumber": 1,
    }
    response = client.post("/process", json=req_payload)
    assert response.status_code == 200
    data = response.json()

    assert data["schemaVersion"] == "2.0"
    assert data["profile"] == "jp-receipt-v1"
    assert data["extractionStatus"] in ("OK", "NEEDS_REVIEW")
    assert "fields" in data

    fields = data["fields"]
    assert "merchantName" in fields
    assert "セブン-イレブン" in (fields["merchantName"]["value"] or "")
    assert "transactionDate" in fields
    assert fields["transactionDate"]["value"] == "2023-10-15"
    assert "totalAmount" in fields
    assert fields["totalAmount"]["value"] == "1540"

    # Currency provenance
    assert "currency" in fields
    assert fields["currency"]["value"] == "JPY"
    assert fields["currency"]["source"] == "ocr_evidence"

    # Capabilities assert no external AI
    caps = data["capabilities"]
    assert caps["allowsExternalAiFallback"] is False
    assert caps["maxPages"] == 1


def test_jp_pipeline_single_page_limitation():
    """Requesting pageNumber > 1 under jp-receipt-v1 must fail with single-page violation."""
    req_payload = {
        "imageBase64": create_mock_image_base64(),
        "profile": "jp-receipt-v1",
        "pageNumber": 2,
    }
    response = client.post("/process", json=req_payload)
    assert response.status_code == 200
    data = response.json()

    assert data["schemaVersion"] == "2.0"
    assert data["extractionStatus"] == "FAILED"
    assert data["modelVersion"] is None
    assert any("maxPages=1" in w for w in data["warnings"])


def test_jp_pipeline_unsupported_locale_vietnamese():
    """Vietnamese receipt yields UNSUPPORTED_LOCALE and never invokes remote fallback."""
    pipeline = get_document_pipeline()
    mock_engine = MagicMock()
    mock_engine.ocr.return_value = [
        [
            [[[10, 10], [200, 10], [200, 40], [10, 40]], ("HÓA ĐƠN BÁN HÀNG", 0.98)],
            [[[10, 50], [200, 50], [200, 80], [10, 80]], ("CÀ PHÊ TRUNG NGUYÊN", 0.96)],
            [[[10, 90], [200, 90], [200, 120], [10, 120]], ("Ngày: 14/09/2026", 0.95)],
            [[[10, 130], [200, 130], [200, 160], [10, 160]], ("Tổng tiền: 120.000 đ", 0.99)],
        ]
    ]
    pipeline._ppocr._engine = mock_engine

    with patch.object(pipeline._gemini, "extract") as mock_gemini:
        req_payload = {
            "imageBase64": create_mock_image_base64(),
            "profile": "jp-receipt-v1",
        }
        response = client.post("/process", json=req_payload)
        assert response.status_code == 200
        data = response.json()

        assert data["schemaVersion"] == "2.0"
        assert data["extractionStatus"] == "UNSUPPORTED_LOCALE"
        assert data["modelVersion"] is None
        assert data["fields"] == {}
        assert any("Vietnamese receipt detected" in w for w in data["warnings"])
        # Assert Gemini was NEVER invoked
        mock_gemini.assert_not_called()


def test_jp_pipeline_unsupported_locale_english():
    """Pure English receipt without Japanese markers yields UNSUPPORTED_LOCALE."""
    pipeline = get_document_pipeline()
    mock_engine = MagicMock()
    mock_engine.ocr.return_value = [
        [
            [[[10, 10], [200, 10], [200, 40], [10, 40]], ("WALMART SUPERCENTER", 0.98)],
            [[[10, 50], [200, 50], [200, 80], [10, 80]], ("09/14/2026", 0.95)],
            [[[10, 90], [200, 90], [200, 120], [10, 120]], ("TOTAL $45.20", 0.99)],
        ]
    ]
    pipeline._ppocr._engine = mock_engine

    req_payload = {
        "imageBase64": create_mock_image_base64(),
        "profile": "jp-receipt-v1",
    }
    response = client.post("/process", json=req_payload)
    assert response.status_code == 200
    data = response.json()

    assert data["schemaVersion"] == "2.0"
    assert data["extractionStatus"] == "UNSUPPORTED_LOCALE"
    assert data["modelVersion"] is None
    assert data["fields"] == {}
    assert any("English/foreign receipt detected" in w for w in data["warnings"])


def test_jp_pipeline_model_missing_or_corrupted_fails_gracefully():
    """Uninitialized or corrupted model returns FAILED and NEVER returns OK with empty fields."""
    pipeline = get_document_pipeline()
    broken_extractor = MagicMock()
    broken_extractor.is_ready = False
    pipeline._jp_extractor = broken_extractor

    req_payload = {
        "imageBase64": create_mock_image_base64(),
        "profile": "jp-receipt-v1",
    }
    response = client.post("/process", json=req_payload)
    assert response.status_code == 200
    data = response.json()

    assert data["schemaVersion"] == "2.0"
    assert data["extractionStatus"] == "FAILED"
    assert data["modelVersion"] is None
    assert data["fields"] == {}


def test_jp_pipeline_ocr_failure_fails_gracefully():
    """OCR failure or empty detection returns FAILED with explicit warning."""
    pipeline = get_document_pipeline()
    mock_engine = MagicMock()
    mock_engine.ocr.side_effect = RuntimeError("PaddleOCR CUDA out of memory")
    pipeline._ppocr._engine = mock_engine

    req_payload = {
        "imageBase64": create_mock_image_base64(),
        "profile": "jp-receipt-v1",
    }
    response = client.post("/process", json=req_payload)
    assert response.status_code == 200
    data = response.json()

    assert data["schemaVersion"] == "2.0"
    assert data["extractionStatus"] == "FAILED"
    assert data["modelVersion"] is None
    assert any("OCR engine failed" in w for w in data["warnings"])


def test_jp_pipeline_low_confidence_abstains_and_yields_needs_review():
    """When candidates have low confidence or text is degraded, returns NEEDS_REVIEW with null values and no remote call."""
    pipeline = get_document_pipeline()
    mock_engine = MagicMock()
    # Degraded Japanese text with no recognizable total or date
    mock_engine.ocr.return_value = [
        [
            [[[10, 10], [200, 10], [200, 40], [10, 40]], ("レシート (不明瞭)", 0.35)],
            [[[10, 50], [200, 50], [200, 80], [10, 80]], ("*** 店舗 ***", 0.40)],
        ]
    ]
    pipeline._ppocr._engine = mock_engine

    with patch.object(pipeline._gemini, "extract") as mock_gemini:
        req_payload = {
            "imageBase64": create_mock_image_base64(),
            "profile": "jp-receipt-v1",
            "pageNumber": 1,
        }
        response = client.post("/process", json=req_payload)
        assert response.status_code == 200
        data = response.json()

        assert data["schemaVersion"] == "2.0"
        assert data["extractionStatus"] == "NEEDS_REVIEW"
        assert data["modelVersion"] is not None
        assert "fields" in data
        assert data["fields"]["totalAmount"]["value"] is None
        assert data["fields"]["transactionDate"]["value"] is None
        mock_gemini.assert_not_called()


def test_jp_pipeline_never_calls_remote_gemini_even_if_requested():
    """Even if engine='gemini' is passed, profile='jp-receipt-v1' routes strictly through local PP-OCR."""
    pipeline = get_document_pipeline()
    mock_engine = MagicMock()
    mock_engine.ocr.return_value = [
        [
            [[[10, 10], [200, 10], [200, 40], [10, 40]], ("ローソン 目黒店", 0.98)],
            [[[10, 50], [200, 50], [200, 80], [10, 80]], ("2023年11月20日", 0.95)],
            [[[10, 90], [200, 90], [200, 120], [10, 120]], ("合計 ¥850", 0.99)],
        ]
    ]
    pipeline._ppocr._engine = mock_engine

    with patch.object(pipeline._gemini, "extract") as mock_gemini:
        req_payload = {
            "imageBase64": create_mock_image_base64(),
            "profile": "jp-receipt-v1",
            "engine": "gemini",
        }
        response = client.post("/process", json=req_payload)
        assert response.status_code == 200
        data = response.json()

        assert data["schemaVersion"] == "2.0"
        assert data["extractionStatus"] in ("OK", "NEEDS_REVIEW")
        assert data["fields"]["totalAmount"]["value"] == "850"
        mock_gemini.assert_not_called()


def test_jp_pipeline_legacy_mode_compatibility():
    """When profile is omitted, pipeline returns legacy Schema v1 ProcessResponse."""
    pipeline = get_document_pipeline()
    mock_engine = MagicMock()
    mock_engine.ocr.return_value = [
        [
            [[[10, 10], [200, 10], [200, 40], [10, 40]], ("STORE", 0.98)],
        ]
    ]
    pipeline._ppocr._engine = mock_engine

    req_payload = {
        "imageBase64": create_mock_image_base64(),
        "engine": "ppocr",
    }
    response = client.post("/process", json=req_payload)
    assert response.status_code == 200
    data = response.json()

    assert data["schemaVersion"] == "1.0"
    assert "evidence" in data
    assert "warnings" in data


def test_health_readiness_reports_jp_model_status():
    """Health check reports UP, engine READY, and jpKieModel status."""
    with patch("app.main._startup_error", None):
        response = client.get("/health")
        assert response.status_code == 200
        data = response.json()

        assert data["status"] == "UP"
        assert data["engine"] == "READY"
        assert "jpKieModel" in data
        assert "jpKieModelVersion" in data


def test_jp_readiness_rejects_missing_model(monkeypatch):
    monkeypatch.setenv("RECEIPT_OCR_PROCESSING_MODE", "jp-local")
    pipeline = get_document_pipeline()
    pipeline._jp_extractor = JpReceiptExtractor(artifact_dir="/missing/jp-kie-artifact")
    with patch("app.main._startup_error", None):
        response = client.get("/health")
    assert response.status_code == 503


def test_legacy_health_does_not_require_jp_artifact(monkeypatch):
    monkeypatch.setenv("RECEIPT_OCR_PROCESSING_MODE", "legacy")
    pipeline = get_document_pipeline()
    pipeline._jp_extractor = JpReceiptExtractor(artifact_dir="/missing/jp-kie-artifact")
    with patch("app.main._startup_error", None):
        response = client.get("/health")
    assert response.status_code == 200
    assert response.json()["jpKieModel"] == "UNAVAILABLE"


def test_jp_png_alpha_exif_uses_oriented_pixels():
    """Unsupported JPEG color modes must not discard the orientation transform."""
    img = Image.new("RGBA", (300, 500), color=(255, 255, 255, 255))
    exif = Image.Exif()
    exif[274] = 6  # EXIF orientation: rotate 90 degrees clockwise.
    buffer = io.BytesIO()
    img.save(buffer, format="PNG", exif=exif)
    pipeline = get_document_pipeline()
    engine = MagicMock()
    engine.ocr.return_value = []
    pipeline._ppocr._engine = engine
    client.post("/process", json={
        "profile": "jp-receipt-v1",
        "imageBase64": base64.b64encode(buffer.getvalue()).decode(),
    })
    assert engine.ocr.call_args.args[0].shape == (300, 500, 3)

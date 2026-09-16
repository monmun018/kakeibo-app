import base64
import io
import pytest
from fastapi.testclient import TestClient
from PIL import Image
from unittest.mock import MagicMock

from app.main import app, get_document_pipeline
import app.main as main_module

client = TestClient(app)


def create_test_image_base64() -> str:
    image = Image.new("RGB", (300, 500), color=(255, 255, 255))
    buffer = io.BytesIO()
    image.save(buffer, format="JPEG")
    return base64.b64encode(buffer.getvalue()).decode("utf-8")


def test_process_endpoint_validation():
    # Sending invalid empty request should return 422
    response = client.post("/process", json={})
    assert response.status_code == 422


def test_process_endpoint_success():
    img_b64 = create_test_image_base64()
    response = client.post(
        "/process",
        json={
            "imageBase64": img_b64,
            "engine": "ppocr",
        },
    )
    assert response.status_code == 200
    data = response.json()
    assert data["schemaVersion"] == "1.0"
    assert "warnings" in data
    assert "evidence" in data
    assert data["engine"] == "ppocr"


def test_process_endpoint_with_mock_engine():
    pipeline = get_document_pipeline()
    mock_engine = MagicMock()
    mock_engine.ocr.return_value = [
        [
            [[[10, 10], [200, 10], [200, 40], [10, 40]], ("Lawson Store", 0.98)],
            [[[10, 50], [200, 50], [200, 80], [10, 80]], ("2026-09-08 14:30", 0.95)],
            [[[10, 90], [200, 90], [200, 120], [10, 120]], ("合計 ¥1,280", 0.99)],
        ]
    ]
    pipeline._ppocr._engine = mock_engine

    img_b64 = create_test_image_base64()
    response = client.post(
        "/process",
        json={
            "imageBase64": img_b64,
            "engine": "ppocr",
        },
    )
    assert response.status_code == 200
    data = response.json()
    assert data["merchantName"] == "Lawson Store"
    assert data["transactionDate"] == "2026-09-08"
    assert data["totalAmount"] == "1280"
    assert data["currency"] == "JPY"
    assert len(data["evidence"]) == 3
    # Check bounding box normalized coordinate range [0, 1000]
    for ev in data["evidence"]:
        box = ev["boundingBox"]
        assert 0 <= box["ymin"] <= 1000
        assert 0 <= box["xmin"] <= 1000
        assert 0 <= box["ymax"] <= 1000
        assert 0 <= box["xmax"] <= 1000


def test_image_endpoint_returns_field_evidence_only_for_detector_boxes(monkeypatch):
    monkeypatch.setattr(
        main_module,
        "run_ocr",
        lambda _: [{
            "rec_texts": ["Lawson Store", "2026-09-08", "合計 ¥1,280"],
            "rec_scores": [0.98, 0.95, 0.99],
            "rec_boxes": [
                [10, 10, 200, 40],
                [10, 50, 200, 80],
                [10, 90, 200, 120],
            ],
        }],
    )
    response = main_module.process_ocr_request(
        base64.b64decode(create_test_image_base64()),
        "receipt.jpg",
        "image/jpeg",
        0.0,
    )

    assert {item.fieldPath for item in response.evidence} == {
        "merchantName",
        "transactionDate",
        "totalAmount",
    }
    assert all(item.boundingBox.ymax > item.boundingBox.ymin for item in response.evidence)

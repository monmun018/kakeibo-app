import io
import pytest
from PIL import Image
from unittest.mock import MagicMock

from app.ocr_normalization import (
    cluster_lines_by_y,
    cluster_lines_with_details,
    normalize_prediction_entries,
    normalize_ocr_output,
)
from app.adapters.ppocr_adapter import PpocrAdapter


def create_dummy_image_bytes(width: int = 800, height: int = 1000) -> bytes:
    img = Image.new("RGB", (width, height), color="white")
    buf = io.BytesIO()
    img.save(buf, format="PNG")
    return buf.getvalue()


def test_dict_format_normalization():
    raw_dict = {
        "rec_texts": ["合計", "￥2,650"],
        "rec_scores": [0.95, 0.90],
        "rec_boxes": [
            [10.0, 100.0, 80.0, 130.0],   # xmin, ymin, xmax, ymax
            [200.0, 102.0, 320.0, 128.0],
        ],
    }
    entries = normalize_prediction_entries(raw_dict)
    assert len(entries) == 2
    assert entries[0]["text"] == "合計"
    assert entries[1]["text"] == "￥2,650"

    lines, scores = normalize_ocr_output(raw_dict)
    assert len(lines) == 1
    assert lines[0] == "合計 ￥2,650"
    assert pytest.approx(scores[0], 0.01) == 0.925


def test_dict_page_number_none_uses_default_page():
    """PaddleX may emit a null page number for a single image."""
    raw_dict = {
        "page_number": None,
        "rec_texts": ["合計", "￥2,650"],
        "rec_scores": [0.95, 0.90],
        "rec_boxes": [
            [10.0, 100.0, 80.0, 130.0],
            [200.0, 102.0, 320.0, 128.0],
        ],
    }

    entries = normalize_prediction_entries(raw_dict)

    assert len(entries) == 2
    assert all(entry["page_number"] == 1 for entry in entries)


def test_legacy_list_format_normalization():
    # [[[[x1,y1],[x2,y2],[x3,y3],[x4,y4]], (text, score)]]
    raw_list = [
        [
            [[10.0, 100.0], [80.0, 100.0], [80.0, 130.0], [10.0, 130.0]],
            ("合計", 0.95),
        ],
        [
            [[200.0, 102.0], [320.0, 102.0], [320.0, 128.0], [200.0, 128.0]],
            ("￥2,650", 0.90),
        ],
    ]
    entries = normalize_prediction_entries(raw_list)
    assert len(entries) == 2

    lines, scores = normalize_ocr_output(raw_list)
    assert len(lines) == 1
    assert lines[0] == "合計 ￥2,650"


def test_multi_page_isolation():
    entries = [
        {
            "text": "Page 1 Total",
            "score": 0.9,
            "xmin": 10.0, "ymin": 100.0, "xmax": 150.0, "ymax": 130.0,
            "page_number": 1,
        },
        {
            "text": "Page 2 Total",
            "score": 0.9,
            "xmin": 160.0, "ymin": 100.0, "xmax": 300.0, "ymax": 130.0,
            "page_number": 2,
        },
    ]
    lines, scores, details = cluster_lines_with_details(entries)
    # Even though Y overlap is identical, different pages must NOT be merged
    assert len(lines) == 2
    assert lines[0] == "Page 1 Total"
    assert lines[1] == "Page 2 Total"
    assert details[0]["page_number"] == 1
    assert details[1]["page_number"] == 2


def test_two_line_legacy_page_is_not_mistaken_for_one_detection():
    raw = [[
        [[[10, 10], [200, 10], [200, 40], [10, 40]], ("レシート", 0.35)],
        [[[10, 50], [200, 50], [200, 80], [10, 80]], ("店舗", 0.40)],
    ]]
    entries = normalize_prediction_entries(raw)
    assert [e["text"] for e in entries] == ["レシート", "店舗"]
    assert all(e["has_source_box"] for e in entries)


def test_ppocr_adapter_dict_support():
    img_bytes = create_dummy_image_bytes(800, 1000)
    mock_engine = MagicMock()
    # Engine returns PaddleX style dict inside a list (or single dict)
    mock_engine.ocr.return_value = [{
        "rec_texts": ["ローソン 渋谷店", "2026-09-11", "合計", "￥1,343"],
        "rec_scores": [0.98, 0.96, 0.95, 0.94],
        "rec_boxes": [
            [50.0, 50.0, 300.0, 80.0],
            [50.0, 100.0, 250.0, 125.0],
            [50.0, 200.0, 120.0, 230.0],
            [200.0, 202.0, 350.0, 228.0],
        ],
    }]

    adapter = PpocrAdapter(paddle_ocr_engine=mock_engine)
    result = adapter.extract(img_bytes, page_number=1)

    assert result.status == "SUCCEEDED"
    assert result.merchant_name == "ローソン 渋谷店"
    assert result.transaction_date == "2026-09-11"
    assert result.currency == "JPY"
    assert result.total_amount == "1343"
    assert "合計 ￥1,343" in result.raw_text
    assert len(result.evidence) >= 3

    # Verify evidence items contain bounding boxes
    total_ev = next((e for e in result.evidence if e.field_path == "totalAmount"), None)
    assert total_ev is not None
    assert total_ev.bounding_box.ymin > 0
    assert total_ev.bounding_box.ymax > total_ev.bounding_box.ymin


def test_ppocr_adapter_legacy_list_support():
    img_bytes = create_dummy_image_bytes(800, 1000)
    mock_engine = MagicMock()
    mock_engine.ocr.return_value = [[
        [[[50.0, 50.0], [300.0, 50.0], [300.0, 80.0], [50.0, 80.0]], ("ローソン 渋谷店", 0.98)],
        [[[50.0, 100.0], [250.0, 100.0], [250.0, 125.0], [50.0, 125.0]], ("2026-09-11", 0.96)],
        [[[50.0, 200.0], [120.0, 200.0], [120.0, 230.0], [50.0, 230.0]], ("合計", 0.95)],
        [[[200.0, 202.0], [350.0, 202.0], [350.0, 228.0], [200.0, 228.0]], ("￥1,343", 0.94)],
    ]]

    adapter = PpocrAdapter(paddle_ocr_engine=mock_engine)
    result = adapter.extract(img_bytes, page_number=1)

    assert result.status == "SUCCEEDED"
    assert result.merchant_name == "ローソン 渋谷店"
    assert result.total_amount == "1343"
    assert "合計 ￥1,343" in result.raw_text


def test_ppocr_missing_boxes_do_not_create_synthetic_evidence():
    """OCR text without source coordinates must remain usable without fake grounding."""
    img_bytes = create_dummy_image_bytes(800, 1000)
    mock_engine = MagicMock()
    mock_engine.ocr.return_value = [{
        "rec_texts": ["ローソン 渋谷店", "2026-09-11", "合計 ￥1,343"],
        "rec_scores": [0.98, 0.96, 0.94],
    }]

    result = PpocrAdapter(paddle_ocr_engine=mock_engine).extract(img_bytes, page_number=1)

    assert result.raw_text
    assert result.merchant_name == "ローソン 渋谷店"
    assert result.transaction_date == "2026-09-11"
    assert result.evidence == []

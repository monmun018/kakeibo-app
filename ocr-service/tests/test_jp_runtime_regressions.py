"""Regressions for observed OCR evidence and JP locale decisions."""

import io
from unittest.mock import Mock

import pytest
from PIL import Image

from app.adapters.ppocr_adapter import PpocrAdapter
from app.jp_kie.contracts import OcrDocument, OcrPolygon
from app.jp_kie.extractor import JpReceiptExtractor
from app.jp_kie.artifact import JpKieArtifact


def image_bytes():
    output = io.BytesIO()
    Image.new("RGB", (800, 1000)).save(output, format="PNG")
    return output.getvalue()


def test_missing_detector_boxes_do_not_become_grounded_regions():
    engine = Mock()
    engine.ocr.return_value = [{"rec_texts": ["テスト店", "合計 ￥1343"]}]
    document, warnings = PpocrAdapter(engine).extract_ocr_document(image_bytes())

    assert document.raw_text == "テスト店\n合計 ￥1343"
    assert document.polygons == []
    assert warnings
    result = JpReceiptExtractor(allow_unweighted=True).extract(document)
    assert result["regions"] == []
    assert result["extractionStatus"] != "OK"
    assert result["rawText"] == document.raw_text
    assert result["fields"] == {}
    assert any(w.startswith("OCR_GEOMETRY_MISSING:") for w in result["warnings"])


@pytest.mark.parametrize("confidence", [None, 0.0, 0.91])
def test_observed_confidence_and_line_order_survive_adapter(confidence):
    engine = Mock()
    engine.ocr.return_value = [{
        "rec_texts": ["テスト店", "合計 ￥1343"],
        "rec_scores": [confidence, confidence],
        "rec_boxes": [[50, 50, 300, 100], [50, 800, 700, 850]],
    }]
    document, warnings = PpocrAdapter(engine).extract_ocr_document(image_bytes())

    assert warnings == []
    assert [p.confidence for p in document.polygons] == [confidence, confidence]
    assert [p.line_index for p in document.polygons] == [0, 1]
    assert document.polygons[1].box_1000 == (800, 62, 850, 875)


def receipt_document(lines):
    return OcrDocument(
        image_id="receipt",
        width=800,
        height=1000,
        raw_text="\n".join(lines),
        polygons=[
            OcrPolygon(str(i), text, (i * 100, 0, i * 100 + 40, 800), 0.98,
                       line_index=i)
            for i, text in enumerate(lines)
        ],
    )


@pytest.mark.parametrize("merchant", ["Café 新宿店", "Caffè 東京店", "Café Étoile 渋谷店"])
def test_japanese_receipt_with_accented_latin_brand_is_not_vietnamese(merchant):
    doc = receipt_document([merchant, "2026年9月14日", "合計 ￥1,343"])
    result = JpReceiptExtractor(allow_unweighted=True).extract(doc)

    assert result["extractionStatus"] in {"OK", "NEEDS_REVIEW"}
    assert result["fields"]["totalAmount"]["value"] == "1343"


@pytest.mark.parametrize("header", ["HÓA ĐƠN", "TỔNG TIỀN", "HOA DON"])
def test_vietnamese_receipt_markers_remain_unsupported(header):
    doc = receipt_document([header, "CÀ PHÊ", "Tổng tiền 120000 VND"])
    result = JpReceiptExtractor(allow_unweighted=True).extract(doc)

    assert result["extractionStatus"] == "UNSUPPORTED_LOCALE"
    assert result["fields"] == {}


@pytest.mark.parametrize("failed_field", ["merchantName", "transactionDate", "totalAmount"])
def test_prediction_failure_discards_partial_fields_and_reports_failure(failed_field):
    extractor = JpReceiptExtractor(artifact=JpKieArtifact(feature_names=["is_null"]))
    for name, ranker in extractor.rankers.items():
        model = Mock()
        model.predict.side_effect = (
            RuntimeError("invalid model features") if name == failed_field
            else lambda rows: [1.0 - row[0] for row in rows]
        )
        ranker.model = model
    doc = receipt_document(["テスト店", "2026年9月14日", "合計 ￥1343"])

    result = extractor.extract(doc)

    assert result["extractionStatus"] == "FAILED"
    assert result["fields"] == {}
    assert result["regions"] == []
    assert result["modelVersion"] == "jp-kie-v1"
    assert any(w.startswith("JP_MODEL_PREDICTION_FAILED:") for w in result["warnings"])

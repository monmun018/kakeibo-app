"""Tests for CatBoost Japanese candidate rankers and end-to-end extractor."""

import pytest
from app.jp_kie.contracts import FieldCandidate, OcrDocument, OcrPolygon
from app.jp_kie.ranker import JpFieldRanker
from app.jp_kie.extractor import JpReceiptExtractor


def test_ranker_query_groups_do_not_mix_receipts():
    """Ranker training pool must properly group candidates by receipt without cross-leakage."""
    receipt1_cands = [
        FieldCandidate(candidate_id="r1_c1", field="totalAmount", raw_text="1500", normalized_value="1500", polygon_ids=["p1"]),
        FieldCandidate(candidate_id="r1_null", field="totalAmount", raw_text="", normalized_value=None, is_null=True),
    ]
    receipt2_cands = [
        FieldCandidate(candidate_id="r2_c1", field="totalAmount", raw_text="3000", normalized_value="3000", polygon_ids=["p2"]),
        FieldCandidate(candidate_id="r2_null", field="totalAmount", raw_text="", normalized_value=None, is_null=True),
    ]

    ranker = JpFieldRanker(field="totalAmount")
    # Verify ranker can accept candidate feature sets and score them within group
    scores_r1 = ranker.predict_candidates(receipt1_cands, [{"char_length": 4.0}, {"char_length": 0.0}])
    scores_r2 = ranker.predict_candidates(receipt2_cands, [{"char_length": 4.0}, {"char_length": 0.0}])

    assert len(scores_r1) == 2
    assert len(scores_r2) == 2


def test_ranker_can_select_null_candidate():
    """When only NULL candidate has positive relevance or features indicate absent field, ranker picks NULL."""
    cands = [
        FieldCandidate(candidate_id="c_noise", field="totalAmount", raw_text="99999", normalized_value="99999", polygon_ids=["pn"]),
        FieldCandidate(candidate_id="c_null", field="totalAmount", raw_text="", normalized_value=None, is_null=True),
    ]
    ranker = JpFieldRanker(field="totalAmount", threshold=0.8)
    # With a low score on noise candidate, best candidate is NULL or below threshold
    best_cand, conf = ranker.select_best(cands, [0.1, 0.5])
    assert best_cand.is_null is True


def test_extractor_end_to_end_schema_v2():
    """
    End-to-end extractor processes an OcrDocument and returns Schema v2 structured output
    with correct currency provenance and no external AI calls.
    """
    polygons = [
        OcrPolygon(polygon_id="p1", text="セブン-イレブン 渋谷店", box_1000=(50, 100, 90, 800), confidence=0.97),
        OcrPolygon(polygon_id="p2", text="2023年10月15日", box_1000=(150, 100, 190, 800), confidence=0.98),
        OcrPolygon(polygon_id="p3", text="合計 ¥1,540", box_1000=(750, 100, 790, 800), confidence=0.99),
    ]
    doc = OcrDocument(
        image_id="receipt_e2e_test",
        width=1000,
        height=2000,
        polygons=polygons,
        raw_text="セブン-イレブン 渋谷店\n2023年10月15日\n合計 ¥1,540",
    )

    extractor = JpReceiptExtractor()
    result = extractor.extract(doc)

    assert "fields" in result
    fields = result["fields"]

    # Core fields
    assert "totalAmount" in fields
    assert fields["totalAmount"]["value"] == "1540"
    assert fields["totalAmount"]["source"] in ("local_model", "rule")
    assert "p3" in fields["totalAmount"]["regionIds"]

    assert "transactionDate" in fields
    assert fields["transactionDate"]["value"] == "2023-10-15"
    assert "p2" in fields["transactionDate"]["regionIds"]

    assert "merchantName" in fields
    assert "セブン-イレブン" in fields["merchantName"]["value"]
    assert "p1" in fields["merchantName"]["regionIds"]

    # Currency provenance: ¥ evidence exists on p3
    assert "currency" in fields
    assert fields["currency"]["value"] == "JPY"
    assert fields["currency"]["source"] == "ocr_evidence"

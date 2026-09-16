"""Tests for Japanese receipt candidate generation, normalization, and hard negatives."""

import inspect
import pytest

from app.jp_kie.contracts import (
    FieldCandidate,
    OcrDocument,
    OcrPolygon,
    transform_box_1000,
)
from app.jp_kie.normalize import (
    normalize_nfkc,
    parse_and_normalize_amount,
    parse_and_normalize_date,
    normalize_merchant_name,
)
from app.jp_kie.candidates import generate_candidates


def test_generate_candidates_signature_no_gt():
    """generate_candidates must NOT accept ground truth or annotations arguments."""
    sig = inspect.signature(generate_candidates)
    param_names = set(sig.parameters.keys())
    assert "gt" not in param_names
    assert "annotations" not in param_names
    assert "labels" not in param_names
    assert "target" not in param_names
    assert "ocr_doc" in param_names
    assert "field" in param_names


def test_candidates_always_include_null():
    """Candidate list must always include an explicit NULL/abstain candidate."""
    doc = OcrDocument(
        image_id="test_001",
        width=1000,
        height=2000,
        polygons=[
            OcrPolygon(polygon_id="p1", text="セブン-イレブン", box_1000=(50, 100, 100, 900), confidence=0.95),
            OcrPolygon(polygon_id="p2", text="合計 ¥1,500", box_1000=(800, 100, 850, 900), confidence=0.98),
        ],
        raw_text="セブン-イレブン\n合計 ¥1,500",
    )
    for field in ["totalAmount", "transactionDate", "merchantName"]:
        candidates = generate_candidates(doc, field)
        null_cands = [c for c in candidates if c.is_null]
        assert len(null_cands) == 1, f"Field {field} must have exactly one NULL candidate"
        assert null_cands[0].normalized_value is None
        assert null_cands[0].polygon_ids == []


def test_amount_normalization_polarity_and_tax_percentages():
    """
    Verify amount normalization:
    1. Hyphens in store/item names do NOT make positive amounts negative.
    2. Negative signs attached to discounts ARE preserved as negative.
    3. Tax percentages (10%, 8%) do NOT shadow actual monetary amounts.
    """
    # 1. Unanchored hyphens must not flip polarity
    assert parse_and_normalize_amount("セブン-イレブン ¥1,500") == "1500"
    assert parse_and_normalize_amount("A-1 ¥2,000") == "2000"
    assert parse_and_normalize_amount("CD-101 ¥500") == "500"

    # 2. Attached signs
    assert parse_and_normalize_amount("値引 -¥100") == "-100"
    assert parse_and_normalize_amount("値引 ▲100") == "-100"
    assert parse_and_normalize_amount("割引 △50") == "-50"

    # 3. Tax percentages do not shadow monetary amounts
    assert parse_and_normalize_amount("内消費税等 (10%) ¥100") == "100"
    assert parse_and_normalize_amount("8%対象 ¥500") == "500"
    assert parse_and_normalize_amount("10%対象 ¥1,000") == "1000"
    assert parse_and_normalize_amount("内消費税等 (8%) ¥40") == "40"

    # 4. Postal codes are rejected and do not parse as amounts
    assert parse_and_normalize_amount("〒123-4567") is None
    assert parse_and_normalize_amount("123-4567") is None
    assert parse_and_normalize_amount("〒 100-0001") is None


def test_hard_negatives_total_amount():
    """
    Receipt with total, subtotal, change, cash tendered, points, discount, and tax lines.
    Candidate generator must:
    1. Identify all amount candidates while preserving context labels.
    2. Rank the true total (合計 ¥1,540) above cash tendered (お預り ¥10,000).
    3. NOT steal cash tendered in a spurious neighbor pairing.
    """
    polygons = [
        OcrPolygon(polygon_id="p1", text="小計 ¥1,000", box_1000=(500, 100, 540, 900), confidence=0.95),
        OcrPolygon(polygon_id="p2", text="内消費税等 (10%) ¥100", box_1000=(550, 100, 590, 900), confidence=0.92),
        OcrPolygon(polygon_id="p3", text="8%対象 ¥500", box_1000=(600, 100, 640, 900), confidence=0.93),
        OcrPolygon(polygon_id="p4", text="内消費税等 (8%) ¥40", box_1000=(650, 100, 690, 900), confidence=0.91),
        OcrPolygon(polygon_id="p5", text="値引 -¥100", box_1000=(700, 100, 740, 900), confidence=0.90),
        OcrPolygon(polygon_id="p6", text="合計 ¥1,540", box_1000=(750, 100, 790, 900), confidence=0.99),
        OcrPolygon(polygon_id="p7", text="お預り ¥10,000", box_1000=(800, 100, 840, 900), confidence=0.96),
        OcrPolygon(polygon_id="p8", text="お釣り ¥8,460", box_1000=(850, 100, 890, 900), confidence=0.97),
        OcrPolygon(polygon_id="p9", text="今回付与ポイント 15 pt", box_1000=(900, 100, 940, 900), confidence=0.88),
    ]
    doc = OcrDocument(
        image_id="test_hard_negatives",
        width=1000,
        height=2000,
        polygons=polygons,
        raw_text="\n".join(p.text for p in polygons),
    )

    candidates = generate_candidates(doc, "totalAmount")
    norm_values = [c.normalized_value for c in candidates if not c.is_null]

    # Total must be among candidates
    assert "1540" in norm_values
    assert "1000" in norm_values
    assert "10000" in norm_values
    assert "8460" in norm_values
    assert "100" in norm_values
    assert "500" in norm_values

    # Candidate 0 must be the actual total (合計 ¥1,540), NOT cash tendered
    assert candidates[0].normalized_value == "1540"
    assert candidates[0].polygon_ids == ["p6"]
    assert candidates[0].metadata.get("has_total_keyword") is True

    # Find cash tendered and verify it retains change/tendered metadata and is NOT tagged as total
    tendered_cand = next(c for c in candidates if c.normalized_value == "10000")
    assert tendered_cand.polygon_ids == ["p7"]
    assert tendered_cand.metadata.get("has_change_keyword") is True
    assert tendered_cand.metadata.get("has_total_keyword") is False


def test_split_label_and_value_across_columns_or_lines():
    """合計 on one line/column and ¥12,800 on another."""
    polygons = [
        OcrPolygon(polygon_id="p_lbl", text="合 計", box_1000=(700, 100, 740, 400), confidence=0.98),
        OcrPolygon(polygon_id="p_val", text="¥12,800", box_1000=(700, 600, 740, 900), confidence=0.99),
    ]
    doc = OcrDocument(
        image_id="test_split_cols",
        width=1000,
        height=2000,
        polygons=polygons,
        raw_text="合 計\n¥12,800",
    )

    candidates = generate_candidates(doc, "totalAmount")
    val_cands = [c for c in candidates if c.normalized_value == "12800"]
    assert len(val_cands) >= 1
    assert "p_val" in val_cands[0].polygon_ids
    assert val_cands[0].metadata.get("has_total_keyword") is True


def test_phone_number_not_confused_with_date():
    """Japanese phone numbers must NOT be extracted as valid dates."""
    phone_texts = [
        "TEL 03-1234-5678",
        "電話: 090-9876-5432",
        "TEL. 0120-123-456",
        "お問合せ: 06-6543-2109",
    ]
    for text in phone_texts:
        parsed = parse_and_normalize_date(text)
        assert parsed is None, f"Phone text '{text}' should not parse as date, got '{parsed}'"

    polygons = [
        OcrPolygon(polygon_id="p1", text="ファミリーマート 渋谷店", box_1000=(50, 100, 90, 900), confidence=0.95),
        OcrPolygon(polygon_id="p2", text="TEL 03-1234-5678", box_1000=(100, 100, 140, 900), confidence=0.94),
        OcrPolygon(polygon_id="p3", text="2023年10月15日(日) 14:30", box_1000=(150, 100, 190, 900), confidence=0.98),
    ]
    doc = OcrDocument(
        image_id="test_phone_date",
        width=1000,
        height=2000,
        polygons=polygons,
        raw_text="\n".join(p.text for p in polygons),
    )
    date_cands = generate_candidates(doc, "transactionDate")
    date_vals = [c.normalized_value for c in date_cands if not c.is_null]
    assert "2023-10-15" in date_vals
    assert not any("1234" in str(v) or "5678" in str(v) for v in date_vals)


def test_date_normalization_reiwa_heisei_gregorian():
    """Test full coverage of Japanese eras, delimiters, whitespace tolerance, and calendar validations."""
    # Gregorian with standard and whitespace variations
    assert parse_and_normalize_date("2023年10月15日") == "2023-10-15"
    assert parse_and_normalize_date("2023年 10月 15日") == "2023-10-15"
    assert parse_and_normalize_date("2023/10/15") == "2023-10-15"
    assert parse_and_normalize_date("2023 / 10 / 15") == "2023-10-15"
    assert parse_and_normalize_date("2023.10.15") == "2023-10-15"
    assert parse_and_normalize_date("2023. 10. 15") == "2023-10-15"
    assert parse_and_normalize_date("2023-10-15") == "2023-10-15"
    assert parse_and_normalize_date("23/10/15") == "2023-10-15"
    assert parse_and_normalize_date("23. 10. 15") == "2023-10-15"

    # Reiwa (令5 = 2018 + 5 = 2023)
    assert parse_and_normalize_date("令和5年10月15日") == "2023-10-15"
    assert parse_and_normalize_date("令和5年 10月 15日") == "2023-10-15"
    assert parse_and_normalize_date("令05年10月15日") == "2023-10-15"
    assert parse_and_normalize_date("R5.10.15") == "2023-10-15"
    assert parse_and_normalize_date("R5 . 10 . 15") == "2023-10-15"
    assert parse_and_normalize_date("R05/10/15") == "2023-10-15"
    assert parse_and_normalize_date("令和元年5月1日") == "2019-05-01"

    # Heisei (平30 = 1988 + 30 = 2018)
    assert parse_and_normalize_date("平成30年4月1日") == "2018-04-01"
    assert parse_and_normalize_date("平成30年 4月 1日") == "2018-04-01"
    assert parse_and_normalize_date("H30.4.1") == "2018-04-01"
    assert parse_and_normalize_date("平成元年1月8日") == "1989-01-08"

    # Calendar validation (strict rejection of invalid dates)
    assert parse_and_normalize_date("2023年2月29日") is None  # 2023 is not a leap year
    assert parse_and_normalize_date("2024年2月29日") == "2024-02-29"  # 2024 is a leap year
    assert parse_and_normalize_date("2023年4月31日") is None  # April has 30 days
    assert parse_and_normalize_date("2023年13月1日") is None  # Month 13 is invalid

    # Missing year: must NOT assume current year!
    assert parse_and_normalize_date("10月15日") is None
    assert parse_and_normalize_date("10/15") is None


def test_merchant_name_candidates_and_filtering():
    """Merchant candidate generation filters out receipt noise and preserves store branches."""
    polygons = [
        OcrPolygon(polygon_id="p0", text="** 領収書 **", box_1000=(20, 300, 50, 700), confidence=0.92),
        OcrPolygon(polygon_id="p1", text="ローソン 新宿フロント店", box_1000=(60, 200, 110, 800), confidence=0.97),
        OcrPolygon(polygon_id="p2", text="東京都新宿区西新宿8-1-2", box_1000=(120, 200, 150, 800), confidence=0.91),
        OcrPolygon(polygon_id="p3", text="TEL 03-5330-1234", box_1000=(160, 200, 190, 800), confidence=0.95),
        OcrPolygon(polygon_id="p4", text="登録番号: T1234567890123", box_1000=(200, 200, 230, 800), confidence=0.93),
        OcrPolygon(polygon_id="p5", text="おにぎり ¥140", box_1000=(300, 100, 340, 900), confidence=0.98),
    ]
    doc = OcrDocument(
        image_id="test_merchant",
        width=1000,
        height=2000,
        polygons=polygons,
        raw_text="\n".join(p.text for p in polygons),
    )

    candidates = generate_candidates(doc, "merchantName")
    norm_values = [c.normalized_value for c in candidates if not c.is_null]

    # Store with branch should be among top candidates
    assert any("ローソン" in v and "新宿フロント店" in v for v in norm_values)

    # Boilerplate alone must NOT be a valid merchant name
    assert "** 領収書 **" not in norm_values
    assert not any("T1234567890123" in v for v in norm_values)


def test_golden_box_transform_exif_and_resize():
    """
    Golden test: Bounding box transformation after EXIF orientation (rotation/transposition)
    and image resize scaling strictly preserves polygon ID and maps correctly to [0, 1000] space.
    """
    # 1. Test EXIF Orientation 6 (90 degrees CW rotation, common on portrait smartphone receipts)
    # Original image: W=1000, H=2000. Box on original at x in [100, 300], y in [200, 400]
    raw_poly = [[100, 200], [300, 200], [300, 400], [100, 400]]
    # After 90 deg CW: (x, y) -> (H - y, x). Dimensions swap: W'=2000, H'=1000
    # x' in [2000 - 400, 2000 - 200] = [1600, 1800]
    # y' in [100, 300]
    # Normalized box_1000:
    # ymin = 100/1000 * 1000 = 100, ymax = 300/1000 * 1000 = 300
    # xmin = 1600/2000 * 1000 = 800, xmax = 1800/2000 * 1000 = 900
    box_1000, trans_w, trans_h = transform_box_1000(raw_poly, width=1000, height=2000, exif_orientation=6)
    assert trans_w == 2000
    assert trans_h == 1000
    assert box_1000 == (100, 800, 300, 900)

    # 2. Test EXIF Orientation 8 (270 degrees CW rotation)
    # (x, y) -> (y, W - x). Dimensions swap: W'=2000, H'=1000
    box_8, w8, h8 = transform_box_1000(raw_poly, width=1000, height=2000, exif_orientation=8)
    assert w8 == 2000
    assert h8 == 1000
    # x' in [200, 400], y' in [1000 - 300, 1000 - 100] = [700, 900]
    # ymin = 700/1000 * 1000 = 700, ymax = 900/1000 * 1000 = 900
    # xmin = 200/2000 * 1000 = 100, xmax = 400/2000 * 1000 = 200
    assert box_8 == (700, 100, 900, 200)

    # 3. Test Resize Scaling Invariance:
    # Scaling image from 1000x2000 to 2000x4000 (2x) yields exact same normalized box_1000
    scaled_poly = [[pt[0] * 2, pt[1] * 2] for pt in raw_poly]
    box_scaled, _, _ = transform_box_1000(scaled_poly, width=2000, height=4000, exif_orientation=1)
    box_orig, _, _ = transform_box_1000(raw_poly, width=1000, height=2000, exif_orientation=1)
    assert box_scaled == box_orig == (100, 100, 200, 300)

    # 4. Verify OcrDocument.from_ocr_output preserves polygon ID mapping through EXIF transform
    doc = OcrDocument.from_ocr_output(
        image_id="img_exif_test",
        polygons=[
            {
                "polygon_id": "poly_exif_golden",
                "polygon": raw_poly,
                "text": "合計 ¥1,343",
                "confidence": 0.97,
            }
        ],
        image_width=1000,
        image_height=2000,
        exif_orientation=6,
    )
    candidates = generate_candidates(doc, "totalAmount")
    cand = next(c for c in candidates if c.normalized_value == "1343")
    assert cand.polygon_ids == ["poly_exif_golden"]
    assert cand.bounding_box == (100, 800, 300, 900)
    assert cand.confidence == 0.97


def test_box_and_nfkc_preserves_polygon_mapping():
    """Normalization and full-width conversions must never sever the relation to raw polygon ID."""
    p = OcrPolygon(
        polygon_id="poly_jp_123",
        text="合計　￥１，３４３",  # Full-width space, full-width yen, full-width digits
        box_1000=(700, 150, 750, 850),
        confidence=0.94,
    )
    doc = OcrDocument(
        image_id="test_preservation",
        width=1000,
        height=2000,
        polygons=[p],
        raw_text=p.text,
    )

    candidates = generate_candidates(doc, "totalAmount")
    cand = next(c for c in candidates if c.normalized_value == "1343")
    assert cand.polygon_ids == ["poly_jp_123"]
    assert cand.bounding_box == (700, 150, 750, 850)
    assert cand.confidence == 0.94


def test_feature_extraction_invariants():
    """Verify feature extractor contract, missing confidence tracking, and data isolation."""
    from app.jp_kie.features import extract_candidate_features, FEATURE_SCHEMA_VERSION

    polygons = [
        OcrPolygon(polygon_id="p1", text="合計 ¥1,540", box_1000=(800, 100, 850, 900), confidence=0.92),
        OcrPolygon(polygon_id="p2", text="小計 ¥1,400", box_1000=(750, 100, 790, 900), confidence=None),
    ]
    doc = OcrDocument(
        image_id="test_features",
        width=1000,
        height=2000,
        polygons=polygons,
        raw_text="合計 ¥1,540\n小計 ¥1,400",
    )
    candidates = generate_candidates(doc, "totalAmount")

    for cand in candidates:
        feats = extract_candidate_features(cand, doc, candidates)
        assert "image_id" not in feats
        assert "store_name" not in feats
        assert "split" not in feats
        assert "ground_truth" not in feats

        if cand.is_null:
            assert feats["is_null"] == 1.0
            assert feats["norm_ymin"] == -1.0
        else:
            assert feats["is_null"] == 0.0
            assert 0.0 <= feats["norm_ymin"] <= 1.0

        if cand.confidence is not None:
            assert feats["is_confidence_missing"] == 0.0
            assert feats["ocr_confidence"] == cand.confidence
        elif not cand.is_null:
            assert feats["is_confidence_missing"] == 1.0


def test_dev_candidate_recall_gate():
    """
    Candidate recall gate: Candidate recall on totalAmount and transactionDate
    must achieve >= 98% on dev split before proceeding to model training (Task 5).
    """
    import json
    from pathlib import Path
    from training.data import ReceiptDataRecord
    from training.labels import compute_candidate_recall

    dev_dir = Path("data/jp-receipt/dev")
    if not dev_dir.exists():
        pytest.skip("Dev dataset not present on local test runner; tested on GPU server.")

    records = [ReceiptDataRecord.from_dict(json.load(open(jf))) for jf in dev_dir.glob("*.json")]
    if not records:
        pytest.skip("No dev records found in data/jp-receipt/dev.")

    res_total = compute_candidate_recall(records, "totalAmount", max_candidates=30)
    res_date = compute_candidate_recall(records, "transactionDate", max_candidates=30)

    assert res_total["recall"] >= 0.98, f"Total recall {res_total['recall']:.3f} below 98% gate!"
    assert res_date["recall"] >= 0.98, f"Date recall {res_date['recall']:.3f} below 98% gate!"

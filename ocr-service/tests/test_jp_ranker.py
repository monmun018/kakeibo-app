from catboost import Pool
from app.jp_kie.artifact import JpKieArtifact
from app.jp_kie.contracts import FieldCandidate, OcrDocument, OcrPolygon
from app.jp_kie.ranker import JpFieldRanker, select_baseline_candidate
from app.jp_kie.extractor import JpReceiptExtractor
from training.calibrate import PlattCalibrator
from training.data import ReceiptDataRecord
from training.train import build_ranking_dataset


def test_ranker_query_groups_do_not_mix_receipts():
    """Ranker training pool must properly group candidates by receipt without cross-leakage."""
    rec1 = ReceiptDataRecord(
        image_id="101",
        filename="rec101.jpg",
        group_id="store_A",
        fields={"total_amount": {"text": "¥1,500", "polygon_ids": ["p1_3"]}},
        polygons=[
            {"id": "p1_1", "text": "セブン-イレブン", "box_1000": [50, 100, 90, 800], "confidence": 0.98},
            {"id": "p1_2", "text": "2023年10月15日", "box_1000": [120, 100, 160, 800], "confidence": 0.98},
            {"id": "p1_3", "text": "合計 ¥1,500", "box_1000": [700, 100, 740, 800], "confidence": 0.99},
        ],
    )
    rec2 = ReceiptDataRecord(
        image_id="102",
        filename="rec102.jpg",
        group_id="store_B",
        fields={"total_amount": {"text": "¥3,200", "polygon_ids": ["p2_3"]}},
        polygons=[
            {"id": "p2_1", "text": "ローソン", "box_1000": [50, 100, 90, 800], "confidence": 0.98},
            {"id": "p2_2", "text": "2023年10月16日", "box_1000": [120, 100, 160, 800], "confidence": 0.98},
            {"id": "p2_3", "text": "合計 ¥3,200", "box_1000": [750, 100, 790, 800], "confidence": 0.99},
        ],
    )

    # Explicit recognizer outputs in this grouping fixture, independent of GT.
    for rec, amount in ((rec1, "1500"), (rec2, "3200")):
        rec.fields = {"total_amount": amount}
        rec.ocr_document = {
            "width": 1000, "height": 1000,
            "raw_text": f"合計 ¥{amount}",
            "polygons": [{"polygon_id": "ocr-total", "text": f"合計 ¥{amount}",
                          "box_1000": [700, 100, 740, 800], "confidence": 0.9}],
        }
    X, y, groups, feat_names = build_ranking_dataset([rec1, rec2], "totalAmount")

    # 1. Verification of disjoint groups
    unique_groups = sorted(list(set(groups)))
    assert len(unique_groups) == 2
    assert unique_groups == [0, 1]

    # 2. All candidates belonging to rec1 must have group 0, rec2 must have group 1
    # Check that groups is monotonically non-decreasing and has a single transition
    assert groups[0] == 0
    assert groups[-1] == 1
    split_point = groups.index(1)
    assert all(g == 0 for g in groups[:split_point])
    assert all(g == 1 for g in groups[split_point:])

    # 3. Create CatBoost Pool and assert group boundaries are preserved
    pool = Pool(data=X, label=y, group_id=groups)
    assert len(set(pool.get_group_id_hash())) == 2


def test_platt_calibrator_target_smoothing_handles_separable_data():
    """PlattCalibrator with Bayesian target smoothing converges robustly even when targets are 100% positive."""
    # Data with only positive examples (e.g. top-1 accuracy = 100% in a fold)
    scores = [2.5, 3.1, 4.0, 1.8, 2.9]
    labels = [1, 1, 1, 1, 1]

    calib = PlattCalibrator.fit(scores, labels)
    # Scale and bias should be finite real numbers
    assert not (calib.scale != calib.scale)  # not NaN
    assert not (calib.bias != calib.bias)    # not NaN

    # Calibrated probability should be reasonably high for high scores
    prob = calib.calibrate(3.0)
    assert 0.5 <= prob <= 1.0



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

    extractor = JpReceiptExtractor(artifact=JpKieArtifact(), allow_unweighted=True)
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

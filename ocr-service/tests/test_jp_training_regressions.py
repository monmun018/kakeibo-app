"""Behavioral regressions for OCR provenance and disjoint training inputs."""

import json
import sys

import pytest

from app.jp_kie.contracts import FieldCandidate, OcrDocument, OcrPolygon
from training import ocr_cache
from training.data import (
    ReceiptDataRecord, ingest_jawildtext, load_split_records, to_unlabeled_ocr_input,
)
from training.labels import align_labels, compute_candidate_recall
from training.train import build_ranking_dataset


def record():
    return ReceiptDataRecord(
        image_id="receipt", filename="receipt.png",
        fields={"total_amount": {"value": "9999", "polygon_ids": ["gt"]}},
        polygons=[{"polygon_id": "gt", "text": "合計 ¥9,999",
                   "polygon": [[10, 70], [90, 70], [90, 80], [10, 80]]}],
        image_metadata={"width": 100, "height": 100},
    )


def fixture_record():
    rec = record()
    # Explicit independent OCR output: the recognizer misread the total.
    rec.ocr_document = {
        "image_id": "receipt", "width": 100, "height": 100,
        "raw_text": "合計 ¥1,200",
        "polygons": [{"polygon_id": "ocr-7", "text": "合計 ¥1,200",
                      "box_1000": [700, 100, 800, 900],
                      "confidence": None, "line_index": 7}],
    }
    return rec


def test_annotation_only_record_fails_closed():
    with pytest.raises(ValueError, match="OCR|ocr"):
        build_ranking_dataset([record()], "totalAmount")


def test_ground_truth_text_and_geometry_cannot_change_training_features():
    rec = fixture_record()
    before = build_ranking_dataset([rec], "totalAmount")
    rec.polygons[0].update(text="商店", polygon=[[0, 0], [2, 0], [2, 2], [0, 2]])
    rec.fields = {"total_amount": "1200"}
    after = build_ranking_dataset([rec], "totalAmount")
    assert before[0] == after[0]
    assert before[2:] == after[2:]
    assert before[1] != after[1]


def test_ocr_miss_is_not_recalled_from_annotation_text():
    stats = compute_candidate_recall([fixture_record()], "totalAmount")
    assert stats["recalled"] == 0
    assert stats["missed"] == 1


def test_unlabeled_view_contains_only_explicit_ocr():
    view = to_unlabeled_ocr_input(fixture_record())
    assert view["polygons"][0]["text"] == "合計 ¥1,200"
    assert view["polygons"][0]["confidence"] is None


def test_reseed_same_output_ignores_stale_split_records(tmp_path):
    records = [ReceiptDataRecord(image_id=f"item-{i}", filename=f"item-{i}.png")
               for i in range(30)]
    first, _ = ingest_jawildtext(mock_records=records, output_dir=tmp_path, seed=1)
    second, _ = ingest_jawildtext(mock_records=records, output_dir=tmp_path, seed=2)
    assert first.fingerprint_sha256 != second.fingerprint_sha256
    loaded = {s: load_split_records(tmp_path / "split_manifest.json", s)
              for s in ("train", "dev", "blind_test")}
    for split, items in loaded.items():
        assert {r.image_id for r in items} == {r["image_id"] for r in second.splits[split]}
    assert not ({r.image_id for r in loaded["train"]} &
                {r.image_id for r in loaded["blind_test"]})
    # Stale files remain recoverable; the manifest controls membership.
    assert len(list(tmp_path.glob("*/*.json"))) > 30


@pytest.mark.parametrize("attribute,value", [("split", "blind_test"), ("group_id", "wrong")])
def test_split_loader_rejects_record_manifest_disagreement(tmp_path, attribute, value):
    rec = record()
    manifest, _ = ingest_jawildtext(mock_records=[rec], output_dir=tmp_path)
    path = tmp_path / rec.split / "receipt.json"
    data = json.loads(path.read_text())
    data[attribute] = value
    path.write_text(json.dumps(data))
    with pytest.raises(ValueError, match="manifest|split|group"):
        load_split_records(tmp_path / "split_manifest.json", rec.split)


def test_unknown_evidence_id_cannot_make_value_match_positive():
    candidates = [FieldCandidate("value", "totalAmount", "1200", "1200", ["missing"]),
                  FieldCandidate("null", "totalAmount", "", None, is_null=True)]
    result = align_labels(candidates, {"total_amount": {"value": "1200",
                          "polygon_ids": ["missing"]}}, "totalAmount")
    assert result.relevance_scores == [0, 1]
    assert result.is_candidate_miss


def test_geometry_matches_different_ids_and_rejects_coincident_ids():
    candidates = [FieldCandidate("wrong", "totalAmount", "1200", "1200", ["gt"]),
                  FieldCandidate("right", "totalAmount", "1200", "1200", ["ocr-7"]),
                  FieldCandidate("null", "totalAmount", "", None, is_null=True)]
    doc = OcrDocument("receipt", 100, 100, [
        OcrPolygon("gt", "1200", (100, 100, 200, 900)),
        OcrPolygon("ocr-7", "1200", (700, 100, 800, 900)),
    ])
    rec = record()
    annotations = {"fields": {"total_amount": {"value": "1200", "polygon_ids": ["gt"]}},
                   "polygons": rec.polygons, "image_metadata": rec.image_metadata}
    # New optional geometry input must participate in the result, not merely the signature.
    import inspect
    assert "ocr_document" in inspect.signature(align_labels).parameters
    result = align_labels(candidates, annotations, "totalAmount", ocr_document=doc)
    assert result.relevance_scores == [0, 2, 0]


def test_cache_versions_do_not_overwrite_each_other():
    cache = ocr_cache.OcrCache()
    base = dict(image_id="receipt", image_sha256="a" * 64, ocr_engine="ppocr",
                device="cpu", polygons=[], raw_text="", latency_ms=0)
    cache.put(ocr_cache.OcrCacheEntry(**base, model_names=["det", "rec-v1"]))
    cache.put(ocr_cache.OcrCacheEntry(**base, model_names=["det", "rec-v2"]))
    assert len(cache) == 2


def test_fixture_ocr_roundtrip_is_independent_of_annotations():
    restored = ReceiptDataRecord.from_dict(fixture_record().to_dict())
    assert getattr(restored, "ocr_document", None) is not None
    assert to_unlabeled_ocr_input(restored)["polygons"][0]["text"] == "合計 ¥1,200"


def identity():
    return {"ocr_engine": "ppocr", "model_names": ["det", "rec"],
            "model_sha256": {"det": "a" * 64, "rec": "b" * 64},
            "config": {"device": "cpu"},
            "preprocessing_version": "jp-document-v1-exif-rgb-jpeg"}


def cache_loader():
    fn = getattr(ocr_cache, "load_ocr_document", None)
    assert callable(fn), "Image-backed training must load verified OCR rather than annotations"
    return fn


@pytest.mark.parametrize("failure", ["image", "cache", "model", "preprocess", "image_hash"])
def test_cache_loading_fails_closed_for_missing_or_stale_inputs(tmp_path, failure):
    loader = cache_loader()
    rec = fixture_record()
    rec.image_path = "receipt.png"
    (tmp_path / rec.image_path).write_bytes(b"image-content")
    cache = ocr_cache.OcrCache(identity=identity())
    entry = ocr_cache.OcrCacheEntry(
        image_id=rec.image_id, image_sha256=ocr_cache.compute_image_sha256(b"image-content"),
        ocr_engine="ppocr", model_names=["det", "rec"], device="cpu",
        polygons=rec.ocr_document["polygons"], raw_text="合計 ¥1,200", latency_ms=0,
        preprocessing_version="jp-document-v1-exif-rgb-jpeg",
        identity=identity(), width=100, height=100,
    )
    if failure == "image":
        (tmp_path / rec.image_path).unlink()
    elif failure == "model":
        entry.identity["model_sha256"]["rec"] = "c" * 64
    elif failure == "preprocess":
        entry.identity["preprocessing_version"] = "old"
    elif failure == "image_hash":
        (tmp_path / rec.image_path).write_bytes(b"changed-image")
    if failure != "cache":
        cache.put(entry)
    with pytest.raises(ValueError, match="training.ocr_cache"):
        loader(rec, cache, tmp_path)


def test_cache_builder_roundtrip_preserves_runtime_document(tmp_path):
    loader = cache_loader()
    builder = getattr(ocr_cache, "build_ocr_cache", None)
    assert callable(builder)
    rec = record()
    rec.image_path = "receipt.png"
    from PIL import Image
    Image.new("RGB", (100, 100), "white").save(tmp_path / rec.image_path)
    original = (tmp_path / rec.image_path).read_bytes()
    # Only external OCR is replaced; exercise real image, cache IO and dataset features.
    class Adapter:
        def extract_ocr_document(self, image_bytes, image_id):
            assert image_bytes == original + b"normalized"
            return OcrDocument(image_id, 100, 100, [
                OcrPolygon("ocr-7", "合計 ¥1,200", (700, 100, 800, 900),
                           confidence=None, line_index=7),
                OcrPolygon("ocr-8", "雑貨", (850, 100, 900, 900),
                           confidence=0.0, line_index=8),
            ], raw_text="合計 ¥1,200\n雑貨"), []
    cache = ocr_cache.OcrCache(tmp_path / "ocr.jsonl", identity=identity())
    builder([rec], cache, tmp_path, Adapter(), preprocess=lambda b: b + b"normalized")
    loaded = ocr_cache.OcrCache(tmp_path / "ocr.jsonl", identity=identity())
    doc = loader(rec, loaded, tmp_path)
    assert [p.confidence for p in doc.polygons] == [None, 0.0]
    assert [p.line_index for p in doc.polygons] == [7, 8]
    assert doc.polygons[0].box_1000 == (700, 100, 800, 900)
    assert doc.polygons[0].text == "合計 ¥1,200"
    assert loaded.get_by_id(rec.image_id).image_sha256 == ocr_cache.compute_image_sha256(original)
    rows, labels, _, _ = build_ranking_dataset([rec], "totalAmount", cache=loaded, root=tmp_path)
    assert len(rows) >= 2
    assert sum(labels) == 1  # OCR miss: only NULL is positive.


def test_evaluation_uses_cached_ocr_for_metrics(tmp_path):
    from app.jp_kie.artifact import JpKieArtifact
    from training.evaluate import evaluate_split
    JpKieArtifact().save(tmp_path)
    results = evaluate_split([fixture_record()], tmp_path)
    assert results["candidate_recalls"]["totalAmount"] == 0.0
    assert results["baseline_accuracies"]["totalAmount"] == 0.0


@pytest.mark.parametrize("module", ["train", "evaluate"])
def test_training_clis_require_pinned_ocr_arguments(monkeypatch, module):
    import importlib
    cli = importlib.import_module(f"training.{module}")
    monkeypatch.setattr(sys, "argv", [module])
    with pytest.raises(SystemExit) as error:
        cli.main()
    assert error.value.code == 2


def test_identity_changes_with_weights_config_and_preprocessing(tmp_path):
    build_identity = getattr(ocr_cache, "build_runtime_identity", None)
    assert callable(build_identity), "Cache identity must hash actual local OCR model files"
    det, rec = tmp_path / "det", tmp_path / "rec"
    det.mkdir()
    rec.mkdir()
    (det / "weights.bin").write_bytes(b"det-v1")
    (rec / "weights.bin").write_bytes(b"rec-v1")
    options = {"text_detection_model_name": "det", "text_recognition_model_name": "rec",
               "text_detection_model_dir": str(det), "text_recognition_model_dir": str(rec),
               "device": "cpu"}
    first = build_identity(options, package_versions={"paddleocr": "3.fixture"})
    (rec / "weights.bin").write_bytes(b"rec-v2")
    second = build_identity(options, package_versions={"paddleocr": "3.fixture"})
    assert first["model_sha256"] != second["model_sha256"]
    options["device"] = "gpu:0"
    third = build_identity(options, package_versions={"paddleocr": "3.fixture"})
    assert second["config"] != third["config"]
    assert first["preprocessing_version"] == "jp-document-v1-exif-rgb-jpeg"
    del options["text_detection_model_dir"]
    with pytest.raises(ValueError, match="local|model"):
        build_identity(options, package_versions={"paddleocr": "3.fixture"})


def test_cache_cli_reads_real_image_through_runtime_adapter(tmp_path, monkeypatch):
    from PIL import Image
    from app import ocr_engine
    cli = getattr(ocr_cache, "main", None)
    assert callable(cli), "Cache must be buildable with the documented CLI"
    options = {"device": "cpu", "text_detection_model_name": "det", "text_recognition_model_name": "rec"}
    for kind in ("detection", "recognition"):
        path = tmp_path / kind
        path.mkdir()
        (path / "weights.bin").write_bytes(b"fixture-weights")
        options[f"text_{kind}_model_dir"] = str(path)
    # Paddle is unavailable. Only engine construction/package discovery are doubled.
    class Engine:
        def ocr(self, image):
            assert image.shape == (60, 30, 3)  # EXIF orientation 6 transposes 60x30.
            return [{"rec_texts": ["合計 ¥1,200"], "rec_scores": [0.0],
                     "dt_polys": [[[2, 20], [28, 20], [28, 30], [2, 30]]]}]
    monkeypatch.setattr(ocr_engine, "ocr_engine_options", lambda **kwargs: options)
    monkeypatch.setattr(ocr_engine, "create_ocr_engine", lambda **kwargs: Engine())
    monkeypatch.setattr(ocr_cache, "runtime_package_versions", lambda: {"paddleocr": "3.fixture"})
    rec = record()
    ingest_jawildtext(mock_records=[rec], output_dir=tmp_path)
    exif = Image.Exif()
    exif[274] = 6
    Image.new("RGB", (60, 30), "white").save(tmp_path / rec.image_path, exif=exif)
    cache_path, identity_path = tmp_path / "cache.jsonl", tmp_path / "identity.json"
    monkeypatch.setattr(sys, "argv", ["ocr_cache", "--manifest", str(tmp_path / "split_manifest.json"),
                                    "--ocr-cache", str(cache_path), "--ocr-identity", str(identity_path)])
    assert cli() == 0
    cache = ocr_cache.OcrCache(cache_path, identity=json.loads(identity_path.read_text()))
    doc = ocr_cache.load_ocr_document(rec, cache, tmp_path)
    assert (doc.width, doc.height) == (30, 60)
    assert doc.polygons[0].text == "合計 ¥1,200"
    assert doc.polygons[0].confidence == 0.0
    assert doc.polygons[0].line_index == 0
    assert doc.polygons[0].box_1000 == (333, 67, 500, 933)


def test_clustered_ocr_line_aligns_narrow_value_annotation():
    rec = record()
    rec.fields = {"total_amount": {"value": "1200", "polygon_ids": ["gt"]}}
    rec.polygons[0]["polygon"] = [[70, 70], [90, 70], [90, 80], [70, 80]]
    doc = OcrDocument("receipt", 100, 100, [
        OcrPolygon("ocr-line", "合計 ¥1,200", (700, 100, 800, 900)),
        OcrPolygon("whole-page", "1200", (0, 0, 1000, 1000)),
    ])
    candidates = [FieldCandidate("line", "totalAmount", "1200", "1200", ["ocr-line"]),
                  FieldCandidate("page", "totalAmount", "1200", "1200", ["whole-page"]),
                  FieldCandidate("null", "totalAmount", "", None, is_null=True)]
    result = align_labels(candidates, rec.to_dict(), "totalAmount", ocr_document=doc)
    assert result.relevance_scores == [2, 0, 0]


def test_train_evaluate_cli_roundtrip_with_real_catboost_and_pinned_cache(tmp_path, monkeypatch):
    """Exercise both CLIs and real models on tiny OCR fixtures; no accuracy claim."""
    from PIL import Image
    from training import train, evaluate
    from app.jp_kie.artifact import JpKieArtifact
    from app.jp_kie.extractor import JpReceiptExtractor

    records = [ReceiptDataRecord(
        image_id=f"sample-{i}", filename=f"sample-{i}.png",
        fields={"total_amount": str(1200 + i), "date": "2026-09-15",
                "store_name": f"テスト{i}店"},
    ) for i in range(12)]
    manifest, _ = ingest_jawildtext(mock_records=records, output_dir=tmp_path)
    pin = identity()
    pin["package_versions"] = {"paddleocr": "fixture"}
    cache_path, identity_path = tmp_path / "ocr.jsonl", tmp_path / "identity.json"
    cache = ocr_cache.OcrCache(cache_path, identity=pin)
    for i, rec in enumerate(records):
        Image.new("RGB", (100 + i, 100), "white").save(tmp_path / rec.image_path)
        texts = [f"テスト{i}店", "2026年9月15日", f"合計 ¥{1200 + i}"]
        polygons = [OcrPolygon(f"ocr-{j}", text, (100 + j * 300, 100, 200 + j * 300, 900),
                               confidence=0.9, line_index=j).to_dict() for j, text in enumerate(texts)]
        cache.put(ocr_cache.OcrCacheEntry(
            image_id=rec.image_id,
            image_sha256=ocr_cache.compute_image_sha256((tmp_path / rec.image_path).read_bytes()),
            ocr_engine="ppocr", model_names=pin["model_names"], device="cpu",
            polygons=polygons, raw_text="\n".join(texts), latency_ms=1,
            identity=pin, preprocessing_version=pin["preprocessing_version"], width=100 + i, height=100,
        ))
    cache.save()
    identity_path.write_text(json.dumps(pin))
    output = tmp_path / "artifact"
    common = ["--manifest", str(tmp_path / "split_manifest.json"),
              "--ocr-cache", str(cache_path), "--ocr-identity", str(identity_path)]
    monkeypatch.chdir(tmp_path)
    monkeypatch.setattr(sys, "argv", ["train", *common, "--output", str(output), "--iterations", "2", "--depth", "2"])
    assert train.main() == 0
    artifact = JpKieArtifact.load(output)
    assert artifact.ocr_model_hash == ocr_cache.identity_sha256(pin)
    assert artifact.model_card["dataset_revision"] == manifest.revision
    assert len(artifact.model_checksums) == 3
    assert JpReceiptExtractor(artifact_dir=output).is_ready
    monkeypatch.setattr(sys, "argv", ["evaluate", *common, "--artifact", str(output)])
    assert evaluate.main() == 0
    incompatible = ocr_cache.OcrCache(cache_path, identity={**pin, "config": {"device": "gpu:0"}})
    with pytest.raises(ValueError, match="identity"):
        evaluate.evaluate_split([], output, cache=incompatible, root=tmp_path)

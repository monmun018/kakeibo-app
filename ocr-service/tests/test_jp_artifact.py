"""Tests for Japanese KIE artifact serialization, checksum verification, and integrity."""

import json
from pathlib import Path
import tempfile
import pytest

from catboost import CatBoostRanker, Pool
from app.jp_kie.artifact import JpKieArtifact
from app.jp_kie.contracts import FieldCandidate
from app.jp_kie.ranker import JpFieldRanker


def test_artifact_save_and_load_roundtrip():
    """Artifact save and load round-trip preserves all configurations, checksums, and model predictions."""
    with tempfile.TemporaryDirectory() as tmpdir:
        art_dir = Path(tmpdir) / "test_artifact"
        art_dir.mkdir(parents=True, exist_ok=True)

        # Train a real minimal CatBoost ranker to verify prediction preservation
        pool = Pool(
            data=[[0.1, 0.2], [0.3, 0.4], [0.5, 0.6], [0.7, 0.8]],
            label=[1, 0, 1, 0],
            group_id=[0, 0, 1, 1],
        )
        cat_model = CatBoostRanker(iterations=10, depth=2, loss_function="PairLogit", random_seed=42)
        cat_model.fit(pool, verbose=False)
        total_model_path = art_dir / "model_totalAmount.cbm"
        cat_model.save_model(str(total_model_path))

        # Dummy model weights for remaining fields
        (art_dir / "model_transactionDate.cbm").write_bytes(b"mock_date_weights_data")
        (art_dir / "model_merchantName.cbm").write_bytes(b"mock_merchant_weights_data")

        # Generate predictions before save
        test_cands = [
            FieldCandidate(candidate_id="c1", field="totalAmount", raw_text="100", normalized_value="100"),
            FieldCandidate(candidate_id="c2", field="totalAmount", raw_text="200", normalized_value="200"),
        ]
        test_feats = [{"f1": 0.25, "f2": 0.35}, {"f1": 0.65, "f2": 0.75}]
        ranker_before = JpFieldRanker(
            field="totalAmount",
            model_path=total_model_path,
            feature_names=["f1", "f2"],
        )
        scores_before = ranker_before.predict_candidates(test_cands, test_feats)

        artifact = JpKieArtifact(
            artifact_version="jp-kie-v1",
            profile="jp-receipt-v1",
            feature_schema_version="v1",
            feature_names=["f1", "f2"],
            candidate_version="v1",
            normalizer_version="v1",
            ocr_engine="ppocr",
            ocr_model_hash="sha256_mock_ppocr_weights",
            split_fingerprint_sha256="sha256_mock_split_fingerprint",
            git_commit="mock_commit_sha",
            thresholds={"totalAmount": 0.65, "transactionDate": 0.70, "merchantName": 0.60},
            calibrators={"totalAmount": {"scale": 1.5, "bias": -0.5}},
            model_card={
                "model_name": "jp-kie-ranker",
                "limitations": "Japanese receipts only. Max 1 page.",
                "license": "Internal Proprietary",
            },
        )

        artifact.save(art_dir)
        assert (art_dir / "artifact_manifest.json").exists()

        # Load back and verify metadata + checksums
        loaded = JpKieArtifact.load(art_dir, verify_checksum=True)
        assert loaded.artifact_version == "jp-kie-v1"
        assert loaded.profile == "jp-receipt-v1"
        assert loaded.feature_schema_version == "v1"
        assert loaded.thresholds["totalAmount"] == 0.65
        assert loaded.ocr_engine == "ppocr"
        assert len(loaded.model_checksums) == 3

        # Verify predictions after round-trip are numerically identical
        ranker_after = JpFieldRanker(
            field="totalAmount",
            model_path=art_dir / "model_totalAmount.cbm",
            feature_names=loaded.feature_names,
        )
        scores_after = ranker_after.predict_candidates(test_cands, test_feats)
        assert scores_before == pytest.approx(scores_after, abs=1e-6)



def test_artifact_checksum_verification_failure():
    """Tampering with a saved model file must cause load to raise a ValueError."""
    with tempfile.TemporaryDirectory() as tmpdir:
        art_dir = Path(tmpdir) / "tampered_artifact"
        art_dir.mkdir(parents=True, exist_ok=True)

        (art_dir / "model_totalAmount.cbm").write_bytes(b"original_weights")
        artifact = JpKieArtifact(
            artifact_version="jp-kie-v1",
            profile="jp-receipt-v1",
            feature_schema_version="v1",
            feature_names=["f1", "f2"],
            thresholds={"totalAmount": 0.5},
        )
        artifact.save(art_dir)

        # Tamper with model file
        (art_dir / "model_totalAmount.cbm").write_bytes(b"tampered_bytes_corruption")

        with pytest.raises(ValueError, match="Checksum mismatch"):
            JpKieArtifact.load(art_dir, verify_checksum=True)


def test_artifact_feature_schema_mismatch_failure():
    """Manifest with mismatched feature schema version must raise ValueError."""
    with tempfile.TemporaryDirectory() as tmpdir:
        art_dir = Path(tmpdir) / "schema_mismatch"
        art_dir.mkdir(parents=True, exist_ok=True)

        artifact = JpKieArtifact(
            artifact_version="jp-kie-v1",
            profile="jp-receipt-v1",
            feature_schema_version="v999_incompatible",
            feature_names=["f1"],
        )
        artifact.save(art_dir)

        with pytest.raises(ValueError, match="Incompatible feature schema"):
            JpKieArtifact.load(art_dir, verify_checksum=False, expected_feature_schema="v1")

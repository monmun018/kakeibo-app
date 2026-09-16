"""
Japanese KIE Model Artifact Management (Task 5).

Handles serialization, loading, and strict cryptographic integrity verification
of trained CatBoost ranker models, feature schemas, calibrators, and model cards.

Invariants:
1. Cryptographic Checksums: All saved model weights are checksummed (SHA-256);
   load() validates checksums before deserialization, rejecting tampered files.
2. Schema Version Locking: Rejects artifacts with mismatched feature schema versions.
3. Complete Provenance: Stores OCR engine version/hash, dataset split hash, git commit SHA,
   decision thresholds, and model cards.
"""

from __future__ import annotations

import dataclasses
import hashlib
import json
import logging
import os
from pathlib import Path
from typing import Any, Dict, List, Optional, Union

logger = logging.getLogger(__name__)

DEFAULT_FEATURE_SCHEMA_VERSION = "v1"
DEFAULT_CANDIDATE_VERSION = "v1"
DEFAULT_NORMALIZER_VERSION = "v1"


def compute_file_sha256(filepath: Union[Path, str]) -> str:
    """Compute SHA-256 hexadecimal digest for a file."""
    h = hashlib.sha256()
    with open(filepath, "rb") as f:
        while chunk := f.read(65536):
            h.update(chunk)
    return h.hexdigest()


@dataclasses.dataclass
class JpKieArtifact:
    """
    Complete locked artifact container for Japanese Receipt KIE rankers.

    Attributes:
        artifact_version: Identifier of the artifact bundle (e.g. 'jp-kie-v1').
        profile: Associated profile (e.g. 'jp-receipt-v1').
        feature_schema_version: Feature extraction schema version ('v1').
        feature_names: List of tabular feature names in deterministic order.
        candidate_version: Version of candidate generator used during training.
        normalizer_version: Version of text/amount/date normalizer used.
        ocr_engine: Associated OCR engine identifier ('ppocr').
        ocr_model_hash: Checksum/identifier of OCR model weights.
        split_fingerprint_sha256: Hash of the dataset split manifest used.
        git_commit: Git commit SHA at train time.
        thresholds: Calibrated confidence decision threshold per field.
        calibrators: Learned calibration parameters (Platt scaling / temperature).
        model_checksums: Mapping of model filename to SHA-256 digest.
        model_card: Structured metadata documenting model scope, limits, and metrics.
    """
    artifact_version: str = "jp-kie-v1"
    profile: str = "jp-receipt-v1"
    feature_schema_version: str = DEFAULT_FEATURE_SCHEMA_VERSION
    feature_names: List[str] = dataclasses.field(default_factory=list)
    candidate_version: str = DEFAULT_CANDIDATE_VERSION
    normalizer_version: str = DEFAULT_NORMALIZER_VERSION
    ocr_engine: str = "ppocr"
    ocr_model_hash: str = ""
    split_fingerprint_sha256: str = ""
    git_commit: str = ""
    thresholds: Dict[str, float] = dataclasses.field(default_factory=lambda: {
        "totalAmount": 0.50,
        "transactionDate": 0.50,
        "merchantName": 0.50,
    })
    calibrators: Dict[str, Any] = dataclasses.field(default_factory=dict)
    model_checksums: Dict[str, str] = dataclasses.field(default_factory=dict)
    model_card: Dict[str, Any] = dataclasses.field(default_factory=dict)

    def to_manifest_dict(self) -> Dict[str, Any]:
        """Convert metadata to JSON-serializable manifest dictionary."""
        return {
            "artifact_version": self.artifact_version,
            "profile": self.profile,
            "feature_schema_version": self.feature_schema_version,
            "feature_names": self.feature_names,
            "candidate_version": self.candidate_version,
            "normalizer_version": self.normalizer_version,
            "ocr_engine": self.ocr_engine,
            "ocr_model_hash": self.ocr_model_hash,
            "split_fingerprint_sha256": self.split_fingerprint_sha256,
            "git_commit": self.git_commit,
            "thresholds": self.thresholds,
            "calibrators": self.calibrators,
            "model_checksums": self.model_checksums,
            "model_card": self.model_card,
        }

    def save(self, dir_path: Union[Path, str]) -> Path:
        """
        Save artifact manifest, model card, and register checksums for all model files in directory.
        """
        out_dir = Path(dir_path)
        out_dir.mkdir(parents=True, exist_ok=True)

        # 1. Checksum all .cbm model files present in out_dir
        for model_file in sorted(out_dir.glob("model_*.cbm")):
            self.model_checksums[model_file.name] = compute_file_sha256(model_file)

        # 2. Write model_card.json if present
        if self.model_card:
            card_path = out_dir / "model_card.json"
            with open(card_path, "w", encoding="utf-8") as f:
                json.dump(self.model_card, f, indent=2, ensure_ascii=False)

        # 3. Write artifact_manifest.json
        manifest_path = out_dir / "artifact_manifest.json"
        with open(manifest_path, "w", encoding="utf-8") as f:
            json.dump(self.to_manifest_dict(), f, indent=2, ensure_ascii=False)

        logger.info("Saved JpKieArtifact '%s' to %s", self.artifact_version, out_dir)
        return out_dir

    @classmethod
    def load(
        cls,
        dir_path: Union[Path, str],
        verify_checksum: bool = True,
        expected_feature_schema: str = DEFAULT_FEATURE_SCHEMA_VERSION,
    ) -> JpKieArtifact:
        """
        Load artifact from directory, verifying cryptographic checksums and schema compatibility.
        """
        target_dir = Path(dir_path)
        manifest_path = target_dir / "artifact_manifest.json"
        if not manifest_path.exists():
            raise FileNotFoundError(f"Artifact manifest not found: {manifest_path}")

        with open(manifest_path, "r", encoding="utf-8") as f:
            data = json.load(f)

        artifact = cls(
            artifact_version=data.get("artifact_version", "unknown"),
            profile=data.get("profile", "jp-receipt-v1"),
            feature_schema_version=data.get("feature_schema_version", DEFAULT_FEATURE_SCHEMA_VERSION),
            feature_names=list(data.get("feature_names", [])),
            candidate_version=data.get("candidate_version", DEFAULT_CANDIDATE_VERSION),
            normalizer_version=data.get("normalizer_version", DEFAULT_NORMALIZER_VERSION),
            ocr_engine=data.get("ocr_engine", "ppocr"),
            ocr_model_hash=data.get("ocr_model_hash", ""),
            split_fingerprint_sha256=data.get("split_fingerprint_sha256", ""),
            git_commit=data.get("git_commit", ""),
            thresholds=dict(data.get("thresholds", {})),
            calibrators=dict(data.get("calibrators", {})),
            model_checksums=dict(data.get("model_checksums", {})),
            model_card=dict(data.get("model_card", {})),
        )

        # Schema compatibility check
        if expected_feature_schema and artifact.feature_schema_version != expected_feature_schema:
            raise ValueError(
                f"Incompatible feature schema '{artifact.feature_schema_version}', "
                f"expected '{expected_feature_schema}'"
            )

        # Cryptographic integrity verification
        if verify_checksum and artifact.model_checksums:
            for filename, expected_sha in artifact.model_checksums.items():
                file_path = target_dir / filename
                if not file_path.exists():
                    raise FileNotFoundError(f"Missing model weight file '{filename}' in artifact: {target_dir}")
                actual_sha = compute_file_sha256(file_path)
                if actual_sha != expected_sha:
                    raise ValueError(
                        f"Checksum mismatch for model file '{filename}'. "
                        f"Expected {expected_sha}, got {actual_sha}."
                    )

        return artifact

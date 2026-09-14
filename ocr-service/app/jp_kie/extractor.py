"""
Japanese Receipt Key Information Extractor (Task 5).

Provides unified extraction pipeline for Japanese receipts:
OCR Document -> Candidate Generation -> Feature Extraction -> CatBoost Ranking -> Schema v2 Output.

Strict Invariants:
1. NO External AI Fallbacks: strictly local inference without Gemini/VLM remote calls.
2. Structured Schema v2 Output: produces validated field contracts with provenance tracking.
3. Currency Provenance: reports 'ocr_evidence' if Japanese currency symbols exist,
   else 'profile_default' (JPY). Foreign currency conflicts trigger warnings/review.
4. Abstains cleanly when confidence is below threshold or when NULL candidate wins.
"""

from __future__ import annotations

import logging
from pathlib import Path
import re
from typing import Any, Dict, List, Optional, Set, Tuple, Union

from app.jp_kie.artifact import JpKieArtifact
from app.jp_kie.candidates import generate_candidates
from app.jp_kie.contracts import FieldCandidate, OcrDocument
from app.jp_kie.features import extract_candidate_dataset_rows
from app.jp_kie.ranker import JpFieldRanker

logger = logging.getLogger(__name__)

CORE_FIELDS = ("merchantName", "transactionDate", "totalAmount")


class JpReceiptExtractor:
    """
    End-to-end local information extractor for Japanese receipts (jp-receipt-v1 profile).
    """

    def __init__(
        self,
        artifact: Optional[JpKieArtifact] = None,
        artifact_dir: Optional[Union[Path, str]] = None,
    ) -> None:
        if artifact is not None:
            self.artifact = artifact
        elif artifact_dir is not None and Path(artifact_dir).exists():
            self.artifact = JpKieArtifact.load(artifact_dir, verify_checksum=True)
        else:
            self.artifact = JpKieArtifact()

        # Initialize ranker for each core field
        self.rankers: Dict[str, JpFieldRanker] = {}
        for field in CORE_FIELDS:
            model_path = None
            if artifact_dir:
                m_file = Path(artifact_dir) / f"model_{field}.cbm"
                if m_file.exists():
                    model_path = m_file

            thresh = self.artifact.thresholds.get(field, 0.50)
            calib = self.artifact.calibrators.get(field, {"scale": 1.0, "bias": 0.0})

            self.rankers[field] = JpFieldRanker(
                field=field,
                model_path=model_path,
                feature_names=self.artifact.feature_names,
                threshold=thresh,
                calibrator_params=calib,
            )

    def extract(self, ocr_doc: OcrDocument) -> Dict[str, Any]:
        """
        Extract structured fields, geometry, confidence, and provenance from an OCR document.
        """
        fields: Dict[str, Any] = {}
        warnings: List[str] = []

        # 1. Extract core fields via candidate generation + ranker scoring
        for field in CORE_FIELDS:
            candidates = generate_candidates(ocr_doc, field=field, max_candidates=30)
            feat_rows, _ = extract_candidate_dataset_rows(ocr_doc, candidates)

            ranker = self.rankers[field]
            raw_scores = ranker.predict_candidates(candidates, feat_rows)
            best_cand, conf = ranker.select_best(candidates, raw_scores)

            if best_cand.is_null or not best_cand.normalized_value:
                fields[field] = {
                    "value": None,
                    "source": "local_model",
                    "confidence": None,
                    "regionIds": [],
                }
            else:
                fields[field] = {
                    "value": best_cand.normalized_value,
                    "source": "local_model" if ranker.model is not None else "rule",
                    "confidence": round(float(conf), 4),
                    "regionIds": list(best_cand.polygon_ids),
                }

        # 2. Extract currency and verify currency provenance
        currency_val = "JPY"
        currency_source = "profile_default"
        currency_region_ids: List[str] = []

        foreign_currency_detected = False
        foreign_currency_name = ""

        # Scan OCR polygons for currency indicators
        for p in ocr_doc.polygons:
            text = p.text or ""
            # Check foreign currency conflicts
            if re.search(r"(\$|USD|EUR|€|VND|₫|AUD)", text, re.IGNORECASE):
                foreign_currency_detected = True
                foreign_currency_name = text.strip()
                break
            # Check Japanese currency symbols
            if re.search(r"[¥￥円]", text):
                currency_source = "ocr_evidence"
                currency_region_ids.append(p.polygon_id)

        if foreign_currency_detected:
            warnings.append(f"Foreign currency indicator detected in receipt: '{foreign_currency_name}'.")

        fields["currency"] = {
            "value": currency_val,
            "source": currency_source,
            "confidence": 0.99 if currency_source == "ocr_evidence" else None,
            "regionIds": currency_region_ids,
        }

        # 3. Determine extractionStatus
        has_all_core = all(
            fields.get(f) and fields[f].get("value")
            for f in CORE_FIELDS
        )

        if foreign_currency_detected:
            status = "NEEDS_REVIEW"
        elif has_all_core:
            status = "OK"
        else:
            status = "NEEDS_REVIEW"

        # 4. Map regions for Schema v2
        regions = [
            {
                "id": p.polygon_id,
                "page": 1,
                "box": {
                    "ymin": p.box_1000[0],
                    "xmin": p.box_1000[1],
                    "ymax": p.box_1000[2],
                    "xmax": p.box_1000[3],
                },
                "text": p.text,
                "confidence": p.confidence,
            }
            for p in ocr_doc.polygons
        ]

        return {
            "schemaVersion": "2.0",
            "profile": self.artifact.profile,
            "extractionStatus": status,
            "modelVersion": self.artifact.artifact_version,
            "fields": fields,
            "regions": regions,
            "pages": [{"pageNumber": 1, "width": ocr_doc.width, "height": ocr_doc.height}],
            "warnings": warnings,
            "rawText": ocr_doc.raw_text,
            "capabilities": {
                "supportedMimeTypes": ["image/jpeg", "image/png"],
                "maxPages": 1,
                "supportedFields": list(CORE_FIELDS) + ["currency"],
                "allowsExternalAiFallback": False,
            },
        }

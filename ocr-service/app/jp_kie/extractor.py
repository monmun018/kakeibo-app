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
from app.jp_kie.ranker import JpFieldRanker, JpRankerPredictionError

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
        allow_unweighted: bool = False,
    ) -> None:
        self.is_corrupt = False
        self.corruption_error: Optional[str] = None
        self.allow_unweighted = allow_unweighted

        target_dir: Optional[Path] = None
        if artifact is not None:
            self.artifact = artifact
            target_dir = Path(artifact_dir) if artifact_dir else None
        elif artifact_dir is not None:
            target_dir = Path(artifact_dir)
            if target_dir.exists():
                try:
                    self.artifact = JpKieArtifact.load(target_dir, verify_checksum=True)
                except Exception as ex:
                    logger.error("Failed to load artifact from %s: %s", target_dir, ex)
                    self.artifact = JpKieArtifact()
                    self.is_corrupt = True
                    self.corruption_error = str(ex)
            else:
                self.artifact = JpKieArtifact()
                self.is_corrupt = True
                self.corruption_error = f"Artifact directory not found: {target_dir}"
        else:
            # Try default artifact path
            default_dir = Path(__file__).resolve().parent.parent.parent / "artifacts" / "jp-kie-v1"
            if default_dir.exists() and (default_dir / "artifact_manifest.json").exists():
                target_dir = default_dir
                try:
                    self.artifact = JpKieArtifact.load(default_dir, verify_checksum=True)
                except Exception as ex:
                    logger.error("Failed to load default artifact from %s: %s", default_dir, ex)
                    self.artifact = JpKieArtifact()
                    self.is_corrupt = True
                    self.corruption_error = str(ex)
            else:
                self.artifact = JpKieArtifact()

        # Initialize ranker for each core field
        self.rankers: Dict[str, JpFieldRanker] = {}
        for field in CORE_FIELDS:
            model_path = None
            if target_dir and not self.is_corrupt:
                m_file = target_dir / f"model_{field}.cbm"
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

    @property
    def is_ready(self) -> bool:
        """Check if extractor is ready (unweighted allowed if configured or models loaded without corruption)."""
        if self.is_corrupt:
            return False
        has_models = all(r.model is not None for r in self.rankers.values())
        return has_models or self.allow_unweighted


    def extract(self, ocr_doc: OcrDocument) -> Dict[str, Any]:
        """
        Extract structured fields, geometry, confidence, and provenance from an OCR document.
        """
        # 1. Check model readiness: corrupted or uninitialized models must fail explicitly
        if not self.is_ready:
            return {
                "schemaVersion": "2.0",
                "profile": self.artifact.profile,
                "extractionStatus": "FAILED",
                "modelVersion": None,
                "fields": {},
                "regions": [],
                "pages": [{"pageNumber": 1, "width": ocr_doc.width, "height": ocr_doc.height}],
                "warnings": ["JP KIE model weights not loaded or corrupted."],
                "rawText": ocr_doc.raw_text,
                "capabilities": {
                    "supportedMimeTypes": ["image/jpeg", "image/png"],
                    "maxPages": 1,
                    "supportedFields": list(CORE_FIELDS) + ["currency"],
                    "allowsExternalAiFallback": False,
                },
            }

        # 2. Check OCR failure or empty detection
        if not ocr_doc.polygons or not (ocr_doc.raw_text or "").strip():
            return {
                "schemaVersion": "2.0",
                "profile": self.artifact.profile,
                "extractionStatus": "FAILED",
                "modelVersion": None,
                "fields": {},
                "regions": [],
                "pages": [{"pageNumber": 1, "width": ocr_doc.width, "height": ocr_doc.height}],
                "warnings": [
                    "OCR_GEOMETRY_MISSING: Recognized text has no detector evidence."
                    if (ocr_doc.raw_text or "").strip()
                    else "OCR detected no text lines in this image."
                ],
                "rawText": ocr_doc.raw_text,
                "capabilities": {
                    "supportedMimeTypes": ["image/jpeg", "image/png"],
                    "maxPages": 1,
                    "supportedFields": list(CORE_FIELDS) + ["currency"],
                    "allowsExternalAiFallback": False,
                },
            }

        # 3. Unsupported locale detection (Vietnamese or foreign English receipts without Japanese text)
        raw_text = ocr_doc.raw_text or ""
        vi_keywords = ["hóa đơn", "hoa don", "tổng tiền", "tong tien", "ngày", "ngay", "cà phê", "ca phe", "thành tiền", "thanh tien"]
        vi_chars_re = re.compile(r"[àáảãạăằắẳẵặâầấẩẫậèéẻẽẹêềếểễệìíỉĩịòóỏõọôồốổỗộơờớởỡợùúủũụưừứửữựỳýỷỹỵđ]", re.IGNORECASE)
        jp_chars_re = re.compile(r"[\u3040-\u309F\u30A0-\u30FF\u4E00-\u9FAF]")
        has_jp = bool(jp_chars_re.search(raw_text)) or any(s in raw_text for s in ("¥", "￥", "円"))

        # Accented Latin brands (e.g. Café) are not sufficient evidence of a
        # Vietnamese receipt, especially when Japanese receipt text is present.
        vi_receipt_markers = ("hóa đơn", "hoa don", "tổng tiền", "tong tien", "thành tiền", "thanh tien")
        has_vi_receipt_marker = any(kw in raw_text.lower() for kw in vi_receipt_markers)
        if has_vi_receipt_marker or (not has_jp and (
            vi_chars_re.search(raw_text) or any(kw in raw_text.lower() for kw in vi_keywords)
        )):
            return {
                "schemaVersion": "2.0",
                "profile": self.artifact.profile,
                "extractionStatus": "UNSUPPORTED_LOCALE",
                "modelVersion": None,
                "fields": {},
                "regions": [],
                "pages": [{"pageNumber": 1, "width": ocr_doc.width, "height": ocr_doc.height}],
                "warnings": [
                    "UNSUPPORTED_LOCALE: Vietnamese receipt detected. jp-receipt-v1 only supports Japan receipts."
                ],
                "rawText": raw_text,
                "capabilities": {
                    "supportedMimeTypes": ["image/jpeg", "image/png"],
                    "maxPages": 1,
                    "supportedFields": list(CORE_FIELDS) + ["currency"],
                    "allowsExternalAiFallback": False,
                },
            }

        # Pure English/foreign check (no Japanese kana/kanji and has foreign currency or English receipt indicators)
        en_indicators = ["invoice", "walmart", "target", "subtotal", "total $", "cash tender", "change due", "sales tax"]
        has_en = any(ind in raw_text.lower() for ind in en_indicators) or bool(re.search(r"(\$|\bUSD\b|\bEUR\b|€)", raw_text, re.IGNORECASE))
        if not has_jp and has_en:
            return {
                "schemaVersion": "2.0",
                "profile": self.artifact.profile,
                "extractionStatus": "UNSUPPORTED_LOCALE",
                "modelVersion": None,
                "fields": {},
                "regions": [],
                "pages": [{"pageNumber": 1, "width": ocr_doc.width, "height": ocr_doc.height}],
                "warnings": [
                    "UNSUPPORTED_LOCALE: English/foreign receipt detected. jp-receipt-v1 only supports Japan receipts."
                ],
                "rawText": raw_text,
                "capabilities": {
                    "supportedMimeTypes": ["image/jpeg", "image/png"],
                    "maxPages": 1,
                    "supportedFields": list(CORE_FIELDS) + ["currency"],
                    "allowsExternalAiFallback": False,
                },
            }

        fields: Dict[str, Any] = {}
        warnings: List[str] = []

        # 4. Extract core fields via candidate generation + ranker scoring
        for field in CORE_FIELDS:
            candidates = generate_candidates(ocr_doc, field=field, max_candidates=30)
            feat_rows, _ = extract_candidate_dataset_rows(ocr_doc, candidates)

            ranker = self.rankers[field]
            try:
                raw_scores = ranker.predict_candidates(candidates, feat_rows)
            except JpRankerPredictionError:
                # Never return partial fields or calibrate heuristic substitutes
                # with the failed model's probability mapping.
                logger.exception("JP ranker failed for field %s", field)
                return {
                    "schemaVersion": "2.0",
                    "profile": self.artifact.profile,
                    "extractionStatus": "FAILED",
                    "modelVersion": self.artifact.artifact_version,
                    "fields": {},
                    "regions": [],
                    "pages": [{"pageNumber": 1, "width": ocr_doc.width, "height": ocr_doc.height}],
                    "warnings": [f"JP_MODEL_PREDICTION_FAILED: Cannot extract {field}."],
                    "rawText": ocr_doc.raw_text,
                    "capabilities": {
                        "supportedMimeTypes": ["image/jpeg", "image/png"],
                        "maxPages": 1,
                        "supportedFields": list(CORE_FIELDS) + ["currency"],
                        "allowsExternalAiFallback": False,
                    },
                }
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

        # 5. Extract currency and verify currency provenance
        currency_val = "JPY"
        currency_source = "profile_default"
        currency_region_ids: List[str] = []

        foreign_currency_detected = False
        foreign_currency_name = ""

        # Scan OCR polygons for currency indicators
        for p in ocr_doc.polygons:
            text = p.text or ""
            # Check foreign currency conflicts
            if re.search(r"(\$|\bUSD\b|\bEUR\b|€|\bVND\b|₫|\bAUD\b)", text, re.IGNORECASE):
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

        # 6. Determine extractionStatus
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

        # 7. Map regions for Schema v2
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

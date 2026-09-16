"""
Feature Extraction for Japanese Candidate Ranking.

Converts FieldCandidate objects and OcrDocument context into numerical
feature vectors for CatBoost / Tree-based rankers.

Invariants:
1. STRICT ISOLATION: No ground truth, image_id, split name, or dataset row index in features.
2. Preserves missing confidence status as an explicit binary feature.
3. Feature names are deterministic and versioned for schema alignment.
"""

from __future__ import annotations

import math
import re
from typing import Any, Dict, List, Optional, Sequence, Tuple

from app.jp_kie.contracts import FieldCandidate, OcrDocument, OcrPolygon

FEATURE_SCHEMA_VERSION = "v1"

# Unicode blocks for character ratio computations
_KANJI_RE = re.compile(r"[\u4e00-\u9fff]")
_KATAKANA_RE = re.compile(r"[\u30a0-\u30ff]")
_HIRAGANA_RE = re.compile(r"[\u3040-\u309f]")
_ASCII_RE = re.compile(r"[a-zA-Z]")
_DIGIT_RE = re.compile(r"[0-9]")


def _compute_char_ratios(text: str) -> Dict[str, float]:
    """Compute character distribution ratios for Japanese text."""
    length = max(len(text), 1)
    return {
        "digit_ratio": len(_DIGIT_RE.findall(text)) / length,
        "kanji_ratio": len(_KANJI_RE.findall(text)) / length,
        "katakana_ratio": len(_KATAKANA_RE.findall(text)) / length,
        "hiragana_ratio": len(_HIRAGANA_RE.findall(text)) / length,
        "ascii_ratio": len(_ASCII_RE.findall(text)) / length,
    }


def extract_candidate_features(
    candidate: FieldCandidate,
    ocr_doc: OcrDocument,
    all_candidates: Sequence[FieldCandidate],
) -> Dict[str, float]:
    """
    Extract tabular feature dictionary for a single candidate.

    Features include:
    - Spatial & Geometry (norm_ymin, norm_xmin, norm_ymax, norm_xmax, center, area, aspect ratio)
    - OCR Confidence (score, missing flag)
    - Text & Linguistic (char length, script distributions, keyword flags)
    - Context & Domain (relative amount rank, largest amount flag, store suffixes, era flags)
    - Document Aggregates (total line count, candidate count, document-level keyword flags)
    """
    features: Dict[str, float] = {}

    # 1. Document-level context
    doc_polys = ocr_doc.polygons
    doc_num_polys = float(len(doc_polys))
    doc_num_cands = float(len(all_candidates))
    features["doc_num_polygons"] = doc_num_polys
    features["doc_num_candidates"] = doc_num_cands

    # Median box height for font size comparison
    box_heights = [
        max(p.box_1000[2] - p.box_1000[0], 1)
        for p in doc_polys
    ]
    median_height = float(sorted(box_heights)[len(box_heights) // 2]) if box_heights else 30.0

    # 2. NULL candidate features
    if candidate.is_null:
        features["is_null"] = 1.0
        # Spatial features default to -1.0 for NULL candidate
        features["norm_ymin"] = -1.0
        features["norm_xmin"] = -1.0
        features["norm_ymax"] = -1.0
        features["norm_xmax"] = -1.0
        features["norm_center_y"] = -1.0
        features["norm_center_x"] = -1.0
        features["norm_height"] = -1.0
        features["norm_width"] = -1.0
        features["norm_line_index"] = -1.0
        features["char_length"] = 0.0
        features["digit_ratio"] = 0.0
        features["kanji_ratio"] = 0.0
        features["katakana_ratio"] = 0.0
        features["hiragana_ratio"] = 0.0
        features["ascii_ratio"] = 0.0
        features["ocr_confidence"] = 0.0
        features["is_confidence_missing"] = 1.0
        features["relative_font_height"] = 0.0

        # Domain flags for NULL
        features["has_total_keyword"] = 0.0
        features["has_subtotal_keyword"] = 0.0
        features["has_change_keyword"] = 0.0
        features["has_tax_keyword"] = 0.0
        features["has_discount_keyword"] = 0.0
        features["has_point_keyword"] = 0.0
        features["is_largest_amount"] = 0.0
        features["amount_log10"] = 0.0
        features["has_date_keyword"] = 0.0
        features["has_store_suffix"] = 0.0
        features["is_multi_line"] = 0.0
        return features

    features["is_null"] = 0.0

    # 3. Spatial & Geometry features
    box = candidate.bounding_box or (0, 0, 0, 0)
    ymin, xmin, ymax, xmax = box
    norm_ymin = ymin / 1000.0
    norm_xmin = xmin / 1000.0
    norm_ymax = ymax / 1000.0
    norm_xmax = xmax / 1000.0
    cand_height = max(ymax - ymin, 1)

    features["norm_ymin"] = norm_ymin
    features["norm_xmin"] = norm_xmin
    features["norm_ymax"] = norm_ymax
    features["norm_xmax"] = norm_xmax
    features["norm_center_y"] = (norm_ymin + norm_ymax) / 2.0
    features["norm_center_x"] = (norm_xmin + norm_xmax) / 2.0
    features["norm_height"] = cand_height / 1000.0
    features["norm_width"] = max(xmax - xmin, 1) / 1000.0

    line_idx = candidate.metadata.get("line_index", 0)
    features["norm_line_index"] = line_idx / max(doc_num_polys, 1.0)
    features["relative_font_height"] = float(cand_height) / median_height

    # 4. Text & Confidence features
    raw_text = candidate.raw_text or ""
    features["char_length"] = float(len(raw_text))

    ratios = _compute_char_ratios(raw_text)
    features.update(ratios)

    if candidate.confidence is not None:
        features["ocr_confidence"] = float(candidate.confidence)
        features["is_confidence_missing"] = 0.0
    else:
        features["ocr_confidence"] = 0.0
        features["is_confidence_missing"] = 1.0

    # 5. Field-specific Domain features
    meta = candidate.metadata

    # totalAmount features
    features["has_total_keyword"] = 1.0 if meta.get("has_total_keyword") else 0.0
    features["has_subtotal_keyword"] = 1.0 if meta.get("has_subtotal_keyword") else 0.0
    features["has_change_keyword"] = 1.0 if meta.get("has_change_keyword") else 0.0
    features["has_tax_keyword"] = 1.0 if meta.get("has_tax_keyword") else 0.0
    features["has_discount_keyword"] = 1.0 if meta.get("has_discount_keyword") else 0.0
    features["has_point_keyword"] = 1.0 if meta.get("has_point_keyword") else 0.0

    # Numeric value analysis among candidates
    numeric_vals = []
    for c in all_candidates:
        if not c.is_null and c.normalized_value:
            try:
                numeric_vals.append(float(c.normalized_value))
            except ValueError:
                pass

    current_val: Optional[float] = None
    if candidate.normalized_value:
        try:
            current_val = float(candidate.normalized_value)
        except ValueError:
            pass

    if current_val is not None and numeric_vals:
        features["is_largest_amount"] = 1.0 if current_val >= max(numeric_vals) else 0.0
        features["amount_log10"] = math.log10(max(1.0, abs(current_val)))
    else:
        features["is_largest_amount"] = 0.0
        features["amount_log10"] = 0.0

    # transactionDate features
    features["has_date_keyword"] = 1.0 if meta.get("has_date_keyword") else 0.0

    # merchantName features
    features["has_store_suffix"] = 1.0 if meta.get("has_store_suffix") else 0.0
    features["is_multi_line"] = 1.0 if meta.get("is_multi_line") else 0.0

    return features


def extract_candidate_dataset_rows(
    ocr_doc: OcrDocument,
    candidates: Sequence[FieldCandidate],
) -> Tuple[List[Dict[str, float]], List[str]]:
    """
    Extract feature rows for all candidates of a document.
    Returns (feature_rows, feature_names).
    """
    rows: List[Dict[str, float]] = []
    for cand in candidates:
        feat_dict = extract_candidate_features(cand, ocr_doc, candidates)
        rows.append(feat_dict)

    feature_names = sorted(rows[0].keys()) if rows else []
    return rows, feature_names

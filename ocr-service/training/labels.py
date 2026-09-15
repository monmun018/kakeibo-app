"""
Label Alignment and Target Generation for Japanese Receipt Candidate Ranking (Task 4).

Matches extracted candidates with ground truth annotations to generate
relevance labels for ranking models.

Strict Invariants:
1. ONLY in training/: Never imported by production runtime.
2. Positive relevance requires value match AND evidence polygon alignment when evidence exists.
3. If no candidate matches ground truth, the explicit NULL candidate is labeled positive (1),
   instructing the ranker to abstain rather than hallucinate.
4. Ground truth answers are NEVER artificially injected into the candidate set.
5. All candidate misses are tracked and reported explicitly.
"""

from __future__ import annotations

import dataclasses
import logging
from typing import Any, Dict, List, Optional, Sequence, Set, Tuple

from app.jp_kie.contracts import FieldCandidate, OcrDocument, transform_box_1000
from app.metrics import (
    compare_monetary_amount,
    compare_iso_date,
    compare_merchant_name,
)

logger = logging.getLogger(__name__)

FIELD_ALIASES: Dict[str, Tuple[str, ...]] = {
    "totalAmount": ("totalAmount", "total_amount", "total", "totalamount"),
    "transactionDate": ("transactionDate", "date", "transaction_date", "transactiondate"),
    "merchantName": ("merchantName", "store_name", "merchant_name", "merchant", "merchantname"),
}


@dataclasses.dataclass
class CandidateLabelAlignmentResult:
    """
    Result of aligning a candidate pool with ground truth for a single field query group.

    Attributes:
        field: Target field name.
        relevance_scores: Relevance target for each candidate in the input sequence.
        matched_candidate_id: ID of the chosen positive candidate, or None.
        has_positive_match: True if a candidate matched the ground truth value.
        is_candidate_miss: True if ground truth exists but no candidate matched it.
        is_field_absent: True if the field was absent in the ground truth.
    """
    field: str
    relevance_scores: List[int]
    matched_candidate_id: Optional[str] = None
    has_positive_match: bool = False
    is_candidate_miss: bool = False
    is_field_absent: bool = False


def _extract_gt_field_info(annotations: Dict[str, Any], field: str) -> Tuple[Optional[str], Set[str]]:
    """Extract ground truth value and polygon IDs for a field, checking canonical names and aliases."""
    aliases = FIELD_ALIASES.get(field, (field,))

    field_data = None
    fields_dict = annotations.get("fields") if isinstance(annotations.get("fields"), dict) else annotations

    for alias in aliases:
        if alias in fields_dict:
            field_data = fields_dict[alias]
            break

    if field_data is None:
        return None, set()

    if isinstance(field_data, dict):
        val = field_data.get("value")
        raw_poly_ids = field_data.get("polygon_ids") or field_data.get("polygons") or []
        poly_ids = {str(pid) for pid in raw_poly_ids}
        return (str(val).strip() if val is not None else None), poly_ids

    # Plain scalar value
    return str(field_data).strip(), set()


def _is_value_match(cand_val: Optional[str], gt_val: str, field: str) -> bool:
    """Domain-aware equality check between candidate normalized value and ground truth."""
    if cand_val is None:
        return False

    if field in ("totalAmount", "total_amount"):
        return compare_monetary_amount(gt_val, cand_val)
    elif field in ("transactionDate", "date"):
        return compare_iso_date(gt_val, cand_val)
    elif field in ("merchantName", "store_name"):
        return compare_merchant_name(gt_val, cand_val)
    else:
        return str(cand_val).strip() == str(gt_val).strip()


def align_labels(
    candidates: Sequence[FieldCandidate],
    annotations: Dict[str, Any],
    field: str,
    *,
    ocr_document: Optional[OcrDocument] = None,
) -> CandidateLabelAlignmentResult:
    """
    Align a pool of candidates with ground truth annotations to generate ranker labels.

    Relevance mapping:
    - 2: Exact value match AND polygon overlap with ground truth evidence.
    - 1: Exact value match when GT has no evidence (or positive NULL when GT absent/missed).
    - 0: Negative / incorrect candidate.
    """
    gt_val, gt_poly_ids = _extract_gt_field_info(annotations, field)
    evidence_matches = _aligned_ocr_ids(annotations, gt_poly_ids, ocr_document)

    null_cand_idx: Optional[int] = None
    for idx, c in enumerate(candidates):
        if c.is_null:
            null_cand_idx = idx
            break

    # Case 1: Field is absent or null in ground truth
    if not gt_val:
        scores = [0] * len(candidates)
        if null_cand_idx is not None:
            scores[null_cand_idx] = 1
            matched_id = candidates[null_cand_idx].candidate_id
        else:
            matched_id = None

        return CandidateLabelAlignmentResult(
            field=field,
            relevance_scores=scores,
            matched_candidate_id=matched_id,
            has_positive_match=False,
            is_candidate_miss=False,
            is_field_absent=True,
        )

    # Case 2: Field is present in ground truth -> find matching candidates
    scored_candidates: List[Tuple[int, int, FieldCandidate]] = []  # (rel_score, original_index, cand)

    for idx, c in enumerate(candidates):
        if c.is_null:
            continue

        if _is_value_match(c.normalized_value, gt_val, field):
            # Check polygon overlap
            cand_poly_set = {str(pid) for pid in c.polygon_ids}
            has_poly_overlap = bool(cand_poly_set & evidence_matches)
            # Unknown or non-overlapping evidence must remain a miss, even if IDs coincide.
            if gt_poly_ids and not has_poly_overlap:
                continue

            # Graded relevance: 2 for value+polygon match, 1 for value-only match
            rel = 2 if has_poly_overlap else 1
            scored_candidates.append((rel, idx, c))

    if scored_candidates:
        # Sort by relevance descending, then prioritize candidates with keywords or earlier position
        scored_candidates.sort(key=lambda item: (-item[0], item[1]))
        best_rel, best_idx, best_cand = scored_candidates[0]

        scores = [0] * len(candidates)
        # Assign best candidate positive relevance
        scores[best_idx] = best_rel

        return CandidateLabelAlignmentResult(
            field=field,
            relevance_scores=scores,
            matched_candidate_id=best_cand.candidate_id,
            has_positive_match=True,
            is_candidate_miss=False,
            is_field_absent=False,
        )

    # Case 3: Ground truth is present, but NO candidate matched (Candidate Miss!)
    # Crucial Rule: Do NOT inject GT into candidates. Instead, NULL candidate is target (relevance 1)
    scores = [0] * len(candidates)
    if null_cand_idx is not None:
        scores[null_cand_idx] = 1
        matched_id = candidates[null_cand_idx].candidate_id
    else:
        matched_id = None

    return CandidateLabelAlignmentResult(
        field=field,
        relevance_scores=scores,
        matched_candidate_id=matched_id,
        has_positive_match=False,
        is_candidate_miss=True,
        is_field_absent=False,
    )


def _aligned_ocr_ids(annotations: Dict[str, Any], gt_ids: Set[str], doc: Optional[OcrDocument]) -> Set[str]:
    """Match value annotations to OCR lines by coverage and vertical alignment.

    The two ID namespaces are unrelated. Missing coordinates or unresolved IDs
    never become page-sized evidence. Only explicit source geometry is used.
    A clustered line can be wider than the annotated value: require >=50% of
    GT area covered and >=50% vertical IoU, not horizontal/full-box IoU.
    """
    if not gt_ids or doc is None:
        return set()
    meta = annotations.get("image_metadata", {})
    boxes = []
    for p in annotations.get("polygons", []):
        pid = p.get("polygon_id", p.get("id"))
        if pid is None or str(pid) not in gt_ids:
            continue
        box = p.get("box_1000")
        points = p.get("polygon")
        if points is not None:
            if (not meta.get("width") or not meta.get("height")
                    or not isinstance(points, (list, tuple)) or len(points) < 4
                    or any(not isinstance(pt, (list, tuple)) or len(pt) != 2 for pt in points)):
                continue
            try:
                box, _, _ = transform_box_1000(points, meta["width"], meta["height"],
                                              exif_orientation=meta.get("exif_orientation", 1))
            except (ValueError, TypeError, OverflowError):
                continue
        if (isinstance(box, (list, tuple)) and len(box) == 4
                and all(isinstance(v, (int, float)) and 0 <= v <= 1000 for v in box)
                and box[0] < box[2] and box[1] < box[3]):
            boxes.append(box)
    matched = set()
    for p in doc.polygons:
        a = p.box_1000
        for b in boxes:
            vertical_overlap = max(0, min(a[2], b[2]) - max(a[0], b[0]))
            vertical_union = max(a[2], b[2]) - min(a[0], b[0])
            intersection = vertical_overlap * max(0, min(a[3], b[3]) - max(a[1], b[1]))
            gt_area = (b[2] - b[0]) * (b[3] - b[1])
            if (gt_area > 0 and intersection / gt_area >= 0.5
                    and vertical_union > 0 and vertical_overlap / vertical_union >= 0.5):
                matched.add(p.polygon_id)
    return matched


def compute_candidate_recall(
    records: Sequence[Any],
    field: str,
    max_candidates: Optional[int] = 30,
    *,
    cache: Any = None,
    root: Any = None,
) -> Dict[str, Any]:
    """
    Evaluate candidate recall for a field over a sequence of receipt records.

    Strict protocol:
    1. Annotations are stripped from OCR document before candidate generation
       (enforcing strict data isolation).
    2. Measures recall: recalled_count / total_present_in_gt.
    3. Analyzes candidate set sizes (min, max, avg).
    """
    from app.jp_kie.candidates import generate_candidates
    from training.data import ReceiptDataRecord
    from training.ocr_cache import load_ocr_document

    total_with_gt = 0
    recalled = 0
    missed = 0
    cand_counts: List[int] = []

    for item in records:
        if isinstance(item, dict):
            rec = ReceiptDataRecord.from_dict(item)
        elif isinstance(item, ReceiptDataRecord):
            rec = item
        else:
            continue

        gt_val, _ = _extract_gt_field_info(rec.fields, field)
        if not gt_val or not str(gt_val).strip():
            continue

        total_with_gt += 1

        # Strip ground truth to create isolated unlabeled input
        ocr_doc = load_ocr_document(rec, cache, root)

        # Generate candidates without access to GT
        kwargs = {}
        if max_candidates is not None:
            kwargs["max_candidates"] = max_candidates
        candidates = generate_candidates(ocr_doc, field, **kwargs)
        cand_counts.append(len(candidates))

        # Align with ground truth
        alignment = align_labels(candidates, rec.to_dict(), field, ocr_document=ocr_doc)
        if alignment.has_positive_match:
            recalled += 1
        elif alignment.is_candidate_miss:
            missed += 1

    recall_rate = (recalled / total_with_gt) if total_with_gt > 0 else 1.0
    return {
        "field": field,
        "max_candidates": max_candidates,
        "total_with_gt": total_with_gt,
        "recalled": recalled,
        "missed": missed,
        "recall": recall_rate,
        "cand_count_min": min(cand_counts) if cand_counts else 0,
        "cand_count_max": max(cand_counts) if cand_counts else 0,
        "cand_count_avg": (sum(cand_counts) / len(cand_counts)) if cand_counts else 0.0,
    }

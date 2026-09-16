"""
Japanese Receipt Candidate Extraction.

Generates candidate spans for target fields from raw OCR documents without
access to ground truth annotations.

Supports:
- Total amount (with subtotal, change, tax, discount, points hard negative tagging).
- Transaction date (with phone number filtering, era recognition, calendar validation).
- Merchant name (header extraction, branch preservation, noise filtering).
- Explicit NULL / abstain candidate for every field.
"""

from __future__ import annotations

import re
from typing import Any, Dict, List, Optional, Set, Tuple

from app.jp_kie.contracts import FieldCandidate, OcrDocument, OcrPolygon
from app.jp_kie.normalize import (
    normalize_nfkc,
    parse_and_normalize_amount,
    parse_and_normalize_date,
    normalize_merchant_name,
)

# Japanese semantic keywords for total amount and its hard negatives
_TOTAL_KEYWORDS = ("合計", "総合計", "総額", "お買上計", "お買上げ計", "お買上合計", "領収金額", "支払金額", "請求金額", "お支払い", "現計", "税込合計", "合 計")
_SUBTOTAL_KEYWORDS = ("小計", "税抜", "税抜合計", "本体価格", "本体")
_CHANGE_TENDERED_KEYWORDS = ("お預り", "お預かり", "預り", "現預", "お釣り", "お釣", "釣銭")
_DISCOUNT_KEYWORDS = ("値引", "割引", "クーポン", "引")
_POINT_KEYWORDS = ("ポイント", "付与ポイント", "利用ポイント", "累計ポイント", "pt", "Pt", "PT")
_TAX_KEYWORDS = ("10%対象", "8%対象", "消費税", "内消費税", "外税", "税額", "内税")

# Keywords for transaction date
_DATE_KEYWORDS = ("発行", "領収", "日付", "来店", "取引日", "印字")

# Keywords and regex for merchant filtering
_BOILERPLATE_LINE_RE = re.compile(
    r"(?i)^(tel|fax|電話|〒|住所|登録番号|t\d{13}|no\.?|\*{2,}|http|www|\d{1,2}:\d{2}|領収|レシート|お買上|ご利用|様$)"
)
_PURE_AMOUNT_LINE_RE = re.compile(r"^[¥￥円$\d\s,.\-▲△]+$")
_STORE_SUFFIX_RE = re.compile(
    r"(店|支店|営業所|屋|堂|株式会社|有限会社|ストア|スーパー|ショップ|マート|ドラッグ|ベーカリー|クリニック|ss|SS)"
)


def _check_keywords(text: str, keywords: Tuple[str, ...]) -> bool:
    """Check if normalized text contains any of the target keywords."""
    clean = normalize_nfkc(text)
    collapsed = clean.replace(" ", "")
    return any(k in clean or k in collapsed for k in keywords)


def _generate_total_candidates(ocr_doc: OcrDocument, max_candidates: int = 30) -> List[FieldCandidate]:
    """Generate totalAmount candidates, tagging hard negative context."""
    candidates: List[FieldCandidate] = []
    seen_keys: Set[Tuple[str, str]] = set()

    polygons = ocr_doc.polygons

    # Pass 1: Line-by-line amount extraction
    for idx, poly in enumerate(polygons):
        text = poly.text
        if not text:
            continue

        clean_text = normalize_nfkc(text)
        has_total = _check_keywords(clean_text, _TOTAL_KEYWORDS)
        has_subtotal = _check_keywords(clean_text, _SUBTOTAL_KEYWORDS)
        has_change = _check_keywords(clean_text, _CHANGE_TENDERED_KEYWORDS)
        has_discount = _check_keywords(clean_text, _DISCOUNT_KEYWORDS)
        has_point = _check_keywords(clean_text, _POINT_KEYWORDS)
        has_tax = _check_keywords(clean_text, _TAX_KEYWORDS)

        parsed_amount = parse_and_normalize_amount(clean_text)
        if parsed_amount is not None:
            key = (parsed_amount, poly.polygon_id)
            if key not in seen_keys:
                seen_keys.add(key)
                cand_id = f"cand_tot_{len(candidates)}"
                candidates.append(
                    FieldCandidate(
                        candidate_id=cand_id,
                        field="totalAmount",
                        raw_text=text,
                        normalized_value=parsed_amount,
                        polygon_ids=[poly.polygon_id],
                        bounding_box=poly.box_1000,
                        confidence=poly.confidence,
                        context_text=clean_text,
                        metadata={
                            "has_total_keyword": has_total,
                            "has_subtotal_keyword": has_subtotal,
                            "has_change_keyword": has_change,
                            "has_discount_keyword": has_discount,
                            "has_point_keyword": has_point,
                            "has_tax_keyword": has_tax,
                            "line_index": poly.line_index,
                            "y_center": (poly.box_1000[0] + poly.box_1000[2]) // 2,
                        },
                    )
                )

        # Pass 2: Label-only polygon (parsed_amount is None, has_total is True).
        # Pair with adjacent polygon (e.g. amount on right column or line above/below).
        # Invariant: Never pair if current line already has an amount (prevent stealing cash tendered).
        if has_total and parsed_amount is None:
            for neighbor_idx in (idx - 1, idx + 1):
                if 0 <= neighbor_idx < len(polygons):
                    neighbor = polygons[neighbor_idx]
                    neighbor_clean = normalize_nfkc(neighbor.text)

                    # Do NOT pair if neighbor has conflicting negative keywords (e.g. お預り, 小計)
                    if (
                        _check_keywords(neighbor_clean, _SUBTOTAL_KEYWORDS)
                        or _check_keywords(neighbor_clean, _CHANGE_TENDERED_KEYWORDS)
                        or _check_keywords(neighbor_clean, _TAX_KEYWORDS)
                    ):
                        continue

                    n_amount = parse_and_normalize_amount(neighbor.text)
                    if n_amount is not None:
                        key = (n_amount, neighbor.polygon_id)
                        if key not in seen_keys:
                            seen_keys.add(key)
                            cand_id = f"cand_tot_{len(candidates)}"
                            candidates.append(
                                FieldCandidate(
                                    candidate_id=cand_id,
                                    field="totalAmount",
                                    raw_text=f"{text} {neighbor.text}",
                                    normalized_value=n_amount,
                                    polygon_ids=[poly.polygon_id, neighbor.polygon_id],
                                    bounding_box=neighbor.box_1000,
                                    confidence=neighbor.confidence,
                                    context_text=f"{clean_text} | {neighbor.text}",
                                    metadata={
                                        "has_total_keyword": True,
                                        "has_subtotal_keyword": False,
                                        "has_change_keyword": False,
                                        "has_discount_keyword": False,
                                        "has_point_keyword": False,
                                        "has_tax_keyword": False,
                                        "paired_with_label_polygon": poly.polygon_id,
                                        "line_index": neighbor.line_index,
                                        "y_center": (neighbor.box_1000[0] + neighbor.box_1000[2]) // 2,
                                    },
                                )
                            )

    # Sort candidates: total keyword prioritized, negative keywords (change, subtotal) penalized
    def _cand_priority(c: FieldCandidate) -> Tuple[int, int, int]:
        has_total = 1 if c.metadata.get("has_total_keyword") else 0
        has_negative_kw = 1 if (
            c.metadata.get("has_subtotal_keyword")
            or c.metadata.get("has_change_keyword")
            or c.metadata.get("has_tax_keyword")
            or c.metadata.get("has_discount_keyword")
            or c.metadata.get("has_point_keyword")
        ) else 0
        y_center = c.metadata.get("y_center", 0)
        return (-has_total, has_negative_kw, -y_center)

    candidates.sort(key=_cand_priority)
    candidates = candidates[:max_candidates]

    # Explicit NULL candidate
    null_cand = FieldCandidate(
        candidate_id="cand_totalAmount_null",
        field="totalAmount",
        raw_text="",
        normalized_value=None,
        polygon_ids=[],
        bounding_box=None,
        confidence=None,
        is_null=True,
        metadata={"is_null": True},
    )
    candidates.append(null_cand)
    return candidates


def _generate_date_candidates(ocr_doc: OcrDocument, max_candidates: int = 20) -> List[FieldCandidate]:
    """Generate transactionDate candidates with phone rejection and calendar validation."""
    candidates: List[FieldCandidate] = []
    seen_dates: Set[Tuple[str, str]] = set()

    polygons = ocr_doc.polygons
    for poly in polygons:
        text = poly.text
        if not text:
            continue

        clean_text = normalize_nfkc(text)
        parsed_date = parse_and_normalize_date(clean_text)
        if parsed_date is not None:
            key = (parsed_date, poly.polygon_id)
            if key not in seen_dates:
                seen_dates.add(key)
                has_date_kw = _check_keywords(clean_text, _DATE_KEYWORDS)
                cand_id = f"cand_date_{len(candidates)}"
                candidates.append(
                    FieldCandidate(
                        candidate_id=cand_id,
                        field="transactionDate",
                        raw_text=text,
                        normalized_value=parsed_date,
                        polygon_ids=[poly.polygon_id],
                        bounding_box=poly.box_1000,
                        confidence=poly.confidence,
                        context_text=clean_text,
                        metadata={
                            "has_date_keyword": has_date_kw,
                            "line_index": poly.line_index,
                            "y_center": (poly.box_1000[0] + poly.box_1000[2]) // 2,
                        },
                    )
                )

    # Sort candidates by date keyword presence, then proximity to top (dates usually in upper half)
    def _date_priority(c: FieldCandidate) -> Tuple[int, int]:
        has_kw = 1 if c.metadata.get("has_date_keyword") else 0
        y_center = c.metadata.get("y_center", 1000)
        return (-has_kw, y_center)

    candidates.sort(key=_date_priority)
    candidates = candidates[:max_candidates]

    # Explicit NULL candidate
    null_cand = FieldCandidate(
        candidate_id="cand_transactionDate_null",
        field="transactionDate",
        raw_text="",
        normalized_value=None,
        polygon_ids=[],
        bounding_box=None,
        confidence=None,
        is_null=True,
        metadata={"is_null": True},
    )
    candidates.append(null_cand)
    return candidates


def _generate_merchant_candidates(ocr_doc: OcrDocument, max_candidates: int = 30) -> List[FieldCandidate]:
    """Generate merchantName candidates from header region with multi-token combinations and noise filtering."""
    candidates: List[FieldCandidate] = []
    seen_merchants: Set[str] = set()

    # Sort polygons by vertical coordinate first to ensure reliable top-of-receipt ordering
    sorted_polys = sorted(ocr_doc.polygons, key=lambda p: (p.box_1000[0], p.box_1000[1]))

    # Filter clean header polygons (top 15 polygons or box y < 550)
    clean_header_polys: List[Tuple[str, OcrPolygon]] = []
    for p in sorted_polys[:15]:
        if p.box_1000[0] > 550:
            continue
        norm_val = normalize_merchant_name(p.text)
        if not norm_val or len(norm_val) < 2:
            continue
        if _BOILERPLATE_LINE_RE.search(norm_val) or _PURE_AMOUNT_LINE_RE.fullmatch(norm_val):
            continue
        clean_header_polys.append((norm_val, p))

    # Pass 1: Single token candidates
    for norm_val, poly in clean_header_polys:
        if norm_val not in seen_merchants:
            seen_merchants.add(norm_val)
            candidates.append(
                FieldCandidate(
                    candidate_id=f"cand_merch_{len(candidates)}",
                    field="merchantName",
                    raw_text=poly.text,
                    normalized_value=norm_val,
                    polygon_ids=[poly.polygon_id],
                    bounding_box=poly.box_1000,
                    confidence=poly.confidence,
                    context_text=norm_val,
                    metadata={
                        "line_index": poly.line_index,
                        "has_store_suffix": bool(_STORE_SUFFIX_RE.search(norm_val)),
                        "y_center": (poly.box_1000[0] + poly.box_1000[2]) // 2,
                    },
                )
            )

    # Pass 2: 2-token combinations (adjacent or close header lines within distance 3)
    n = len(clean_header_polys)
    for i in range(n):
        for j in range(i + 1, min(i + 4, n)):
            c1, p1 = clean_header_polys[i]
            c2, p2 = clean_header_polys[j]
            combos = [(f"{c1} {c2}", [p1, p2])]
            if _STORE_SUFFIX_RE.search(c1) or not _STORE_SUFFIX_RE.search(c2):
                combos.append((f"{c2} {c1}", [p2, p1]))

            for combo_text, polys in combos:
                if combo_text not in seen_merchants:
                    seen_merchants.add(combo_text)
                    ymin = min(p1.box_1000[0], p2.box_1000[0])
                    xmin = min(p1.box_1000[1], p2.box_1000[1])
                    ymax = max(p1.box_1000[2], p2.box_1000[2])
                    xmax = max(p1.box_1000[3], p2.box_1000[3])
                    candidates.append(
                        FieldCandidate(
                            candidate_id=f"cand_merch_{len(candidates)}",
                            field="merchantName",
                            raw_text=f"{p1.text} {p2.text}",
                            normalized_value=combo_text,
                            polygon_ids=[p1.polygon_id, p2.polygon_id],
                            bounding_box=(ymin, xmin, ymax, xmax),
                            confidence=(
                                min(p1.confidence or 0.0, p2.confidence or 0.0)
                                if p1.confidence is not None and p2.confidence is not None
                                else None
                            ),
                            context_text=combo_text,
                            metadata={
                                "line_index": p1.line_index,
                                "is_multi_line": True,
                                "has_store_suffix": bool(_STORE_SUFFIX_RE.search(combo_text)),
                                "y_center": (ymin + ymax) // 2,
                            },
                        )
                    )

    # Pass 3: 3-token combinations
    for i in range(n - 2):
        c1, p1 = clean_header_polys[i]
        c2, p2 = clean_header_polys[i + 1]
        c3, p3 = clean_header_polys[i + 2]
        combo_text = f"{c1} {c2} {c3}"
        if combo_text not in seen_merchants:
            seen_merchants.add(combo_text)
            ymin = min(p1.box_1000[0], p2.box_1000[0], p3.box_1000[0])
            xmin = min(p1.box_1000[1], p2.box_1000[1], p3.box_1000[1])
            ymax = max(p1.box_1000[2], p2.box_1000[2], p3.box_1000[2])
            xmax = max(p1.box_1000[3], p2.box_1000[3], p3.box_1000[3])
            candidates.append(
                FieldCandidate(
                    candidate_id=f"cand_merch_{len(candidates)}",
                    field="merchantName",
                    raw_text=f"{p1.text} {p2.text} {p3.text}",
                    normalized_value=combo_text,
                    polygon_ids=[p1.polygon_id, p2.polygon_id, p3.polygon_id],
                    bounding_box=(ymin, xmin, ymax, xmax),
                    confidence=None,
                    context_text=combo_text,
                    metadata={
                        "line_index": p1.line_index,
                        "is_multi_line": True,
                        "has_store_suffix": bool(_STORE_SUFFIX_RE.search(combo_text)),
                        "y_center": (ymin + ymax) // 2,
                    },
                )
            )

    def _merch_priority(c: FieldCandidate) -> Tuple[int, int]:
        has_suf = 1 if c.metadata.get("has_store_suffix") else 0
        line_idx = c.metadata.get("line_index", 99)
        return (-has_suf, line_idx)

    candidates.sort(key=_merch_priority)
    candidates = candidates[:max_candidates]

    null_cand = FieldCandidate(
        candidate_id="cand_merchantName_null",
        field="merchantName",
        raw_text="",
        normalized_value=None,
        polygon_ids=[],
        bounding_box=None,
        confidence=None,
        is_null=True,
        metadata={"is_null": True},
    )
    candidates.append(null_cand)
    return candidates


def generate_candidates(
    ocr_doc: OcrDocument,
    field: str,
    max_candidates: int = 30,
) -> List[FieldCandidate]:
    """
    Generate candidates for a specific receipt field.

    Guarantees:
    1. STRICT ISOLATION: Consumes only OCR text and geometry. No ground truth is accessed.
    2. Explicit NULL candidate is always present for model abstain decision.
    3. Retains polygon references for evidence tracking.
    """
    if field in ("totalAmount", "total_amount"):
        return _generate_total_candidates(ocr_doc, max_candidates=max_candidates)
    elif field in ("transactionDate", "date"):
        return _generate_date_candidates(ocr_doc, max_candidates=max_candidates)
    elif field in ("merchantName", "store_name"):
        return _generate_merchant_candidates(ocr_doc, max_candidates=max_candidates)
    else:
        return [
            FieldCandidate(
                candidate_id=f"cand_{field}_null",
                field=field,
                raw_text="",
                normalized_value=None,
                polygon_ids=[],
                is_null=True,
                metadata={"is_null": True},
            )
        ]

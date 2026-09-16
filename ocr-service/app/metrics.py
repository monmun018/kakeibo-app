"""
Evaluation metrics for document understanding and receipt OCR.

Refined per JP receipt plan (Task 3):
1. Decimal monetary comparison: 1343 == 1343.0, missing != 0.
2. ISO calendar date comparison: YYYY-MM-DD canonical validation.
3. Merchant NFKC normalization and whitespace canonicalization.
4. Standard CER (Levenshtein distance / reference length) without artificial 1.0 truncation.
5. Strict accounting: unknown/absent ground truth reported separately.
6. Error classification taxonomy: OCR_MISS, CANDIDATE_MISS, RANKING_MISS, NORMALIZATION_ERROR, EVIDENCE_ERROR, TIMEOUT, ENGINE_FAILURE.
"""

from decimal import Decimal, InvalidOperation
from enum import Enum
import datetime
import re
from typing import Any, Dict, List, Optional
import unicodedata


class ExtractionErrorType(str, Enum):
    """Taxonomy of receipt extraction errors."""
    OCR_MISS = "OCR_MISS"
    CANDIDATE_MISS = "CANDIDATE_MISS"
    RANKING_MISS = "RANKING_MISS"
    NORMALIZATION_ERROR = "NORMALIZATION_ERROR"
    EVIDENCE_ERROR = "EVIDENCE_ERROR"
    TIMEOUT = "TIMEOUT"
    ENGINE_FAILURE = "ENGINE_FAILURE"


def parse_decimal_amount(val: Any) -> Optional[Decimal]:
    """Parse a monetary value into a canonical Decimal, or None if invalid or absent.

    Avoids regex manipulation of dots to preserve proper decimal precision.
    """
    if val is None:
        return None
    raw = str(val).strip()
    if not raw:
        return None
    # Remove currency symbols and formatting commas/spaces
    clean = re.sub(r"[¥￥円$\s,]", "", raw)
    try:
        return Decimal(clean)
    except (InvalidOperation, ValueError):
        return None


def compare_monetary_amount(expected: Any, actual: Any) -> bool:
    """Compare two monetary values numerically.

    Invariants:
    - 1343 == 1343.0 -> True
    - missing != 0 -> False
    - None vs None -> False (unknown/absent GT is not a match)
    """
    if expected is None or actual is None:
        return False
    exp_dec = parse_decimal_amount(expected)
    act_dec = parse_decimal_amount(actual)
    if exp_dec is None or act_dec is None:
        return False
    return exp_dec == act_dec


def parse_iso_date(val: Any) -> Optional[str]:
    """Parse date string into ISO YYYY-MM-DD format with strict calendar validation."""
    if val is None:
        return None
    raw = str(val).strip()
    if not raw:
        return None
    # Match YYYY-MM-DD, YYYY/MM/DD, YYYY年MM月DD日
    m = re.search(r"(\d{4})[年/\-.](\d{1,2})[月/\-.](\d{1,2})", raw)
    if m:
        try:
            year = int(m.group(1))
            month = int(m.group(2))
            day = int(m.group(3))
            d = datetime.date(year, month, day)
            return d.isoformat()
        except (ValueError, OverflowError):
            return None
    return None


def compare_iso_date(expected: Any, actual: Any) -> bool:
    """Compare two dates canonically in ISO format.

    Invariants:
    - 2026年9月14日 == 2026-09-14 -> True
    - Invalid or absent date -> False
    """
    if expected is None or actual is None:
        return False
    exp_iso = parse_iso_date(expected)
    act_iso = parse_iso_date(actual)
    if exp_iso is None or act_iso is None:
        return False
    return exp_iso == act_iso


def normalize_merchant_name(name: Any) -> str:
    """Normalize merchant name using NFKC, lowercase, and collapsed whitespace."""
    if name is None:
        return ""
    norm = unicodedata.normalize("NFKC", str(name)).strip().lower()
    return " ".join(norm.split())


def compare_merchant_name(expected: Any, actual: Any) -> bool:
    """Compare merchant names using NFKC normalization while preserving branch semantics."""
    if expected is None or actual is None:
        return False
    norm_exp = normalize_merchant_name(expected)
    norm_act = normalize_merchant_name(actual)
    if not norm_exp or not norm_act:
        return False
    return norm_exp == norm_act


def compute_field_accuracy(
    ground_truth: Dict[str, Any],
    predictions: Dict[str, Any],
    fields: Optional[List[str]] = None,
) -> Dict[str, Any]:
    """Compute exact-match accuracy across receipt fields.

    Step 1: Determine candidate keys to compare.
    Step 2: Compare values with domain-specific normalizers (Decimal for amount, ISO for date, NFKC for merchant).
    Step 3: Track absent/unknown GT fields separately from evaluated fields.
    Step 4: Return exact match ratio and breakdown.
    """
    keys = fields if fields is not None else list(ground_truth.keys())
    if not keys:
        return {
            "exact_match_ratio": 0.0,
            "matched_fields": 0,
            "total_fields": 0,
            "field_details": {},
            "unknown_gt_fields": [],
        }

    matched = 0
    total = 0
    field_results: Dict[str, bool] = {}
    unknown_gt_fields: List[str] = []

    for key in keys:
        gt_val = ground_truth.get(key)
        pred_val = predictions.get(key)

        # Separate accounting for unknown GT: If GT is missing, it is not evaluated in core accuracy
        if gt_val is None:
            unknown_gt_fields.append(key)
            field_results[key] = False
            continue

        total += 1
        is_match = False

        if key in ("total_amount", "total", "tax_amount", "tax"):
            is_match = compare_monetary_amount(gt_val, pred_val)
        elif key in ("transaction_date", "date"):
            is_match = compare_iso_date(gt_val, pred_val)
        elif key in ("merchant_name", "store_name", "merchant"):
            is_match = compare_merchant_name(gt_val, pred_val)
        else:
            # Generic string matching
            gt_str = str(gt_val).strip()
            pred_str = str(pred_val).strip() if pred_val is not None else ""
            is_match = (gt_str == pred_str)

        field_results[key] = is_match
        if is_match:
            matched += 1

    ratio = matched / total if total > 0 else 0.0
    return {
        "exact_match_ratio": ratio,
        "matched_fields": matched,
        "total_fields": total,
        "field_details": field_results,
        "unknown_gt_fields": unknown_gt_fields,
    }


def compute_total_discrepancy(
    expected: Any,
    actual: Any,
) -> Dict[str, Any]:
    """Compute absolute discrepancy between expected and extracted monetary totals."""
    exp_dec = parse_decimal_amount(expected)
    act_dec = parse_decimal_amount(actual)

    if exp_dec is None or act_dec is None:
        return {
            "expected": float(exp_dec) if exp_dec is not None else None,
            "actual": float(act_dec) if act_dec is not None else None,
            "discrepancy_amount": None,
            "is_exact_match": False,
        }

    diff = abs(exp_dec - act_dec)
    return {
        "expected": float(exp_dec),
        "actual": float(act_dec),
        "discrepancy_amount": float(diff),
        "is_exact_match": diff == Decimal("0"),
    }


def compute_cer(reference: str, hypothesis: str) -> float:
    """Compute standard Character Error Rate (CER) using Levenshtein distance.

    Standard definition: distance / len(reference).
    Does NOT truncate to 1.0. If hypothesis is longer and completely different, CER can exceed 1.0.
    """
    ref = reference or ""
    hyp = hypothesis or ""
    if not ref:
        return 0.0 if not hyp else float(len(hyp))

    len_ref = len(ref)
    len_hyp = len(hyp)

    dp = [[0] * (len_hyp + 1) for _ in range(len_ref + 1)]
    for i in range(len_ref + 1):
        dp[i][0] = i
    for j in range(len_hyp + 1):
        dp[0][j] = j

    for i in range(1, len_ref + 1):
        for j in range(1, len_hyp + 1):
            if ref[i - 1] == hyp[j - 1]:
                dp[i][j] = dp[i - 1][j - 1]
            else:
                dp[i][j] = 1 + min(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1])

    distance = dp[len_ref][len_hyp]
    return distance / len_ref


def classify_extraction_error(
    field_name: str,
    gt_val: Any,
    pred_val: Any,
    raw_ocr_text: str = "",
    candidates: Optional[List[Any]] = None,
    evidence_valid: bool = True,
    is_timeout: bool = False,
    is_engine_error: bool = False,
) -> Optional[ExtractionErrorType]:
    """Classify an extraction failure into the standard error taxonomy.

    Returns None if the extraction was successful.
    """
    if is_timeout:
        return ExtractionErrorType.TIMEOUT
    if is_engine_error:
        return ExtractionErrorType.ENGINE_FAILURE

    # Check if field matched successfully
    is_match = False
    if field_name in ("total_amount", "total", "tax_amount", "tax"):
        is_match = compare_monetary_amount(gt_val, pred_val)
    elif field_name in ("transaction_date", "date"):
        is_match = compare_iso_date(gt_val, pred_val)
    elif field_name in ("merchant_name", "store_name", "merchant"):
        is_match = compare_merchant_name(gt_val, pred_val)
    else:
        is_match = (str(gt_val).strip() == str(pred_val).strip())

    if is_match:
        if not evidence_valid:
            return ExtractionErrorType.EVIDENCE_ERROR
        return None  # Success, no error

    # Diagnosis of failure
    gt_str = str(gt_val).strip() if gt_val is not None else ""
    if not gt_str:
        return None

    # Step 1: Check if the ground truth string appears in raw OCR output
    # Normalize both for search
    norm_gt = normalize_merchant_name(gt_str) if field_name in ("merchant_name", "store_name") else gt_str.replace(" ", "")
    norm_ocr = normalize_merchant_name(raw_ocr_text) if field_name in ("merchant_name", "store_name") else raw_ocr_text.replace(" ", "")

    if norm_gt and norm_gt not in norm_ocr:
        # Ground truth was not transcribed by OCR
        return ExtractionErrorType.OCR_MISS

    # Step 2: OCR found the text. Did candidate generation pick it up?
    if candidates is not None:
        candidate_strs = [str(c).strip() for c in candidates]
        if gt_str not in candidate_strs and norm_gt not in [normalize_merchant_name(c) for c in candidate_strs]:
            return ExtractionErrorType.CANDIDATE_MISS
        # Candidate was present, but ranking selected wrong candidate
        return ExtractionErrorType.RANKING_MISS

    # Step 3: Check normalization mismatch (e.g. date format unparsed or currency format error)
    if pred_val is not None and str(pred_val).strip():
        return ExtractionErrorType.NORMALIZATION_ERROR

    return ExtractionErrorType.CANDIDATE_MISS

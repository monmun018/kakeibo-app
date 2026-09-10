"""Evaluation metrics for document understanding and receipt OCR."""

from typing import Any, Dict, Optional


def compute_field_accuracy(
    ground_truth: Dict[str, Any],
    predictions: Dict[str, Any],
    fields: Optional[list[str]] = None,
) -> Dict[str, Any]:
    """Compute exact-match accuracy across receipt fields.

    Step 1: Determine candidate keys to compare.
    Step 2: Compare values normalized as trimmed strings.
    Step 3: Return exact match ratio and breakdown.
    """
    keys = fields if fields is not None else list(ground_truth.keys())
    if not keys:
        return {"exact_match_ratio": 0.0, "matched_fields": 0, "total_fields": 0}

    matched = 0
    total = 0
    field_results = {}

    for key in keys:
        gt_val = ground_truth.get(key)
        pred_val = predictions.get(key)

        gt_str = str(gt_val).strip() if gt_val is not None else ""
        pred_str = str(pred_val).strip() if pred_val is not None else ""

        is_match = (gt_str == pred_str)
        field_results[key] = is_match
        if is_match:
            matched += 1
        total += 1

    ratio = matched / total if total > 0 else 0.0
    return {
        "exact_match_ratio": ratio,
        "matched_fields": matched,
        "total_fields": total,
        "field_details": field_results,
    }


def compute_total_discrepancy(
    expected: Any,
    actual: Any,
) -> Dict[str, Any]:
    """Compute absolute discrepancy between expected and extracted monetary totals."""
    try:
        exp_val = float(str(expected).replace(",", "").strip())
    except (ValueError, TypeError):
        exp_val = 0.0

    try:
        act_val = float(str(actual).replace(",", "").strip())
    except (ValueError, TypeError):
        act_val = 0.0

    diff = round(abs(exp_val - act_val), 4)
    return {
        "expected": exp_val,
        "actual": act_val,
        "discrepancy_amount": diff,
        "is_exact_match": diff == 0.0,
    }


def compute_cer(reference: str, hypothesis: str) -> float:
    """Compute Character Error Rate (CER) using Levenshtein distance."""
    ref = reference or ""
    hyp = hypothesis or ""
    if not ref:
        return 0.0 if not hyp else 1.0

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
    return min(1.0, distance / len_ref)

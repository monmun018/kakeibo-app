"""
Candidate Ranker and Prediction Scoring for Japanese KIE (Task 5).

Wraps per-field CatBoost ranking models and calibration logic. Unweighted
rankers use baseline heuristics; loaded model prediction failures are explicit.

Invariants:
1. Feature vector alignment: input features are deterministically aligned to feature_names.
2. Confidence calibration: raw ranking margin scores are calibrated to [0.0, 1.0].
3. Abstain decision: if top-scoring candidate has calibrated confidence below threshold
   or if NULL candidate wins, ranker explicitly abstains.
"""

from __future__ import annotations

import logging
from pathlib import Path
from typing import Any, Dict, List, Optional, Sequence, Tuple, Union

from app.jp_kie.contracts import FieldCandidate

logger = logging.getLogger(__name__)


class JpRankerPredictionError(RuntimeError):
    """A loaded ranker cannot score candidates; callers must fail extraction."""


def _default_rule_score(cand: FieldCandidate, feat: Dict[str, float], field: str) -> float:
    """Deterministic heuristic rule scoring used when CatBoost model weights are not loaded."""
    if cand.is_null:
        return 0.0

    score = 0.5
    if field in ("totalAmount", "total_amount"):
        if feat.get("has_total_keyword"):
            score += 2.0
        if feat.get("has_subtotal_keyword"):
            score -= 1.5
        if feat.get("has_change_keyword"):
            score -= 2.0
        if feat.get("has_tax_keyword"):
            score -= 1.0
        if feat.get("is_largest_amount"):
            score += 0.5
    elif field in ("transactionDate", "date"):
        if feat.get("has_date_keyword"):
            score += 2.0
        if feat.get("norm_ymin", 1.0) < 0.35:
            score += 0.5
    elif field in ("merchantName", "store_name"):
        if feat.get("has_store_suffix"):
            score += 1.5
        if feat.get("norm_line_index", 1.0) < 0.25:
            score += 1.0
        if feat.get("is_multi_line"):
            score += 0.5

    return score


def select_baseline_candidate(
    candidates: Sequence[FieldCandidate],
    features: Sequence[Dict[str, float]],
    field: str,
) -> Tuple[FieldCandidate, float]:
    """
    Select best candidate using deterministic heuristic rule scoring.
    Used as the baseline comparator for model evaluation.
    """
    if not candidates or not features:
        null_cand = FieldCandidate(
            candidate_id=f"cand_{field}_null",
            field=field,
            raw_text="",
            normalized_value=None,
            is_null=True,
        )
        return null_cand, 0.0

    scores = [_default_rule_score(c, f, field) for c, f in zip(candidates, features)]
    best_idx = max(range(len(scores)), key=lambda i: scores[i])
    best_cand = candidates[best_idx]
    best_score = scores[best_idx]

    if best_cand.is_null or best_score <= 0.0:
        null_cand = next((c for c in candidates if c.is_null), None)
        if null_cand is None:
            null_cand = FieldCandidate(
                candidate_id=f"cand_{field}_null",
                field=field,
                raw_text="",
                normalized_value=None,
                is_null=True,
            )
        return null_cand, best_score

    return best_cand, best_score


class JpFieldRanker:
    """
    Per-field CatBoost candidate ranker and confidence estimator.
    """

    def __init__(
        self,
        field: str,
        model_path: Optional[Union[Path, str]] = None,
        feature_names: Optional[List[str]] = None,
        threshold: float = 0.50,
        calibrator_params: Optional[Dict[str, float]] = None,
    ) -> None:
        self.field = field
        self.feature_names = feature_names or []
        self.threshold = threshold
        self.calibrator_params = calibrator_params or {"scale": 1.0, "bias": 0.0}
        self.model = None

        if model_path:
            self.load_model(model_path)

    def load_model(self, model_path: Union[Path, str]) -> None:
        """Load trained CatBoost model from file."""
        target = Path(model_path)
        if not target.exists():
            raise FileNotFoundError(f"CatBoost model file not found: {target}")

        try:
            from catboost import CatBoostRanker
            model = CatBoostRanker()
            model.load_model(str(target))
            self.model = model
            logger.info("Loaded CatBoostRanker for field '%s' from %s", self.field, target)
        except Exception as ex:
            logger.warning("Could not load CatBoostRanker for '%s': %s", self.field, ex)
            self.model = None

    def predict_candidates(
        self,
        candidates: Sequence[FieldCandidate],
        feature_dicts: Sequence[Dict[str, float]],
    ) -> List[float]:
        """
        Compute raw ranking scores for a list of candidate feature rows.

        Raise JpRankerPredictionError if a loaded model lacks its feature schema
        or prediction fails. Heuristic scores are only for unweighted rankers.
        """
        if not candidates or not feature_dicts:
            return []

        if self.model is not None:
            if not self.feature_names:
                raise JpRankerPredictionError(
                    f"Missing feature schema for loaded ranker '{self.field}'"
                )
            try:
                # Construct tabular rows ordered strictly by self.feature_names
                matrix: List[List[float]] = []
                for fd in feature_dicts:
                    row = [float(fd.get(fn, 0.0)) for fn in self.feature_names]
                    matrix.append(row)
                raw_preds = self.model.predict(matrix)
                return [float(p) for p in raw_preds]
            except Exception as ex:
                raise JpRankerPredictionError(
                    f"CatBoost prediction failed for '{self.field}': {ex}"
                ) from ex

        # Explicit unweighted baseline scoring
        return [
            _default_rule_score(c, fd, self.field)
            for c, fd in zip(candidates, feature_dicts)
        ]

    def calibrate_score(self, raw_score: float) -> float:
        """Calibrate raw score to probability in [0.0, 1.0]."""
        scale = float(self.calibrator_params.get("scale", 1.0))
        bias = float(self.calibrator_params.get("bias", 0.0))
        z = scale * raw_score + bias
        # Numerically stable sigmoid
        if z < -50.0:
            return 0.0
        if z > 50.0:
            return 1.0
        import math
        return 1.0 / (1.0 + math.exp(-z))

    def select_best(
        self,
        candidates: Sequence[FieldCandidate],
        raw_scores: Sequence[float],
    ) -> Tuple[FieldCandidate, float]:
        """
        Select the highest raw score, then calibrate only that winner's confidence.
        Calibration estimates winner correctness and must not reorder candidates.
        If the winner is below threshold or is NULL, return the NULL candidate
        with the original winner's calibrated confidence.
        """
        if not candidates or not raw_scores:
            null_cand = FieldCandidate(
                candidate_id=f"cand_{self.field}_null",
                field=self.field,
                raw_text="",
                normalized_value=None,
                is_null=True,
            )
            return null_cand, 0.0

        best_idx = max(range(len(raw_scores)), key=lambda i: raw_scores[i])
        best_score = self.calibrate_score(raw_scores[best_idx])
        chosen_candidate = candidates[best_idx]

        # If chosen candidate is NULL or below threshold, abstain
        if chosen_candidate.is_null or best_score < self.threshold:
            # Find or create NULL candidate
            null_cand = next((c for c in candidates if c.is_null), None)
            if null_cand is None:
                null_cand = FieldCandidate(
                    candidate_id=f"cand_{self.field}_null",
                    field=self.field,
                    raw_text="",
                    normalized_value=None,
                    is_null=True,
                )
            return null_cand, best_score

        return chosen_candidate, best_score

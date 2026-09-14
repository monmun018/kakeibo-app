"""
Confidence Calibration and Decision Threshold Tuning for Japanese KIE Rankers (Task 5).

Converts raw ranker margin scores into well-calibrated probabilities using
Platt scaling (logistic sigmoid calibration) fit on out-of-fold predictions.

Invariants:
1. Raw ranker scores are NOT probabilities; they are explicitly calibrated.
2. Calibration parameters are serialized into the artifact manifest.
3. Decision thresholds are tuned on validation (dev) split before test evaluation.
"""

from __future__ import annotations

import dataclasses
import math
from typing import Any, Dict, List, Optional, Sequence, Tuple


def _sigmoid(z: float) -> float:
    """Numerically stable sigmoid function."""
    if z < -50.0:
        return 0.0
    if z > 50.0:
        return 1.0
    return 1.0 / (1.0 + math.exp(-z))


@dataclasses.dataclass
class PlattCalibrator:
    """
    Platt Scaling (logistic sigmoid) calibrator:
    P(y = 1 | s) = 1 / (1 + exp(-(scale * s + bias)))
    """
    scale: float = 1.0
    bias: float = 0.0

    def calibrate(self, score: float) -> float:
        """Calibrate raw score to probability in [0.0, 1.0]."""
        return _sigmoid(self.scale * score + self.bias)

    def calibrate_many(self, scores: Sequence[float]) -> List[float]:
        """Calibrate a sequence of raw scores."""
        return [self.calibrate(s) for s in scores]

    def to_dict(self) -> Dict[str, float]:
        return {"scale": self.scale, "bias": self.bias}

    @classmethod
    def from_dict(cls, data: Dict[str, Any]) -> PlattCalibrator:
        return cls(
            scale=float(data.get("scale", 1.0)),
            bias=float(data.get("bias", 0.0)),
        )

    @classmethod
    def fit(cls, scores: Sequence[float], labels: Sequence[int], max_iter: int = 100) -> PlattCalibrator:
        """
        Fit scale and bias via simple gradient descent / logistic regression on binary targets.
        """
        if len(scores) == 0 or len(labels) == 0 or len(scores) != len(labels):
            return cls(scale=1.0, bias=0.0)

        # Initialize
        scale = 1.0
        bias = 0.0
        lr = 0.05
        n = float(len(scores))

        for _ in range(max_iter):
            grad_scale = 0.0
            grad_bias = 0.0
            for s, y in zip(scores, labels):
                target = 1.0 if y > 0 else 0.0
                p = _sigmoid(scale * s + bias)
                diff = p - target
                grad_scale += diff * s
                grad_bias += diff

            scale -= lr * (grad_scale / n)
            bias -= lr * (grad_bias / n)

        return cls(scale=scale, bias=bias)


def tune_decision_threshold(
    calibrated_confidences: Sequence[float],
    is_correct: Sequence[bool],
    min_confidence: float = 0.30,
    target_high_precision: float = 0.99,
) -> Tuple[float, Dict[str, Any]]:
    """
    Tune decision threshold on validation set.

    Finds optimal threshold balancing coverage and precision, and evaluates
    high-confidence threshold if precision >= 99% is attainable.
    """
    if len(calibrated_confidences) == 0 or len(is_correct) == 0:
        return 0.50, {"optimal_threshold": 0.50, "precision": 0.0, "coverage": 0.0}

    best_threshold = 0.50
    best_f1 = -1.0
    best_stats = {}

    # Test thresholds from 0.30 to 0.95 in 0.05 increments
    for step in range(30, 96, 5):
        t = step / 100.0
        # Filter predictions above threshold
        accepted_correct = [
            corr for conf, corr in zip(calibrated_confidences, is_correct)
            if conf >= t
        ]
        num_accepted = len(accepted_correct)
        if num_accepted == 0:
            continue

        prec = sum(1 for c in accepted_correct if c) / float(num_accepted)
        cov = num_accepted / float(len(is_correct))
        f1 = (2 * prec * cov) / (prec + cov) if (prec + cov) > 0 else 0.0

        if f1 > best_f1:
            best_f1 = f1
            best_threshold = t
            best_stats = {
                "threshold": t,
                "precision": prec,
                "coverage": cov,
                "f1": f1,
            }

    return best_threshold, best_stats

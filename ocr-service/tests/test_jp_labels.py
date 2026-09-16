"""Tests for Japanese receipt label alignment and candidate-annotation matching."""

import inspect
import pytest

from app.jp_kie.contracts import FieldCandidate, OcrDocument, OcrPolygon
from app.jp_kie.candidates import generate_candidates
from training.labels import align_labels, CandidateLabelAlignmentResult


def test_align_labels_signature_and_isolation():
    """align_labels belongs to training.labels and accepts candidates, ground truth annotations, and field."""
    sig = inspect.signature(align_labels)
    params = list(sig.parameters.keys())
    assert "candidates" in params
    assert "annotations" in params
    assert "field" in params


def test_align_labels_exact_match_with_evidence():
    """Candidate matching GT value AND polygon receives positive relevance."""
    candidates = [
        FieldCandidate(
            candidate_id="c0",
            field="totalAmount",
            raw_text="小計 ¥1,000",
            normalized_value="1000",
            polygon_ids=["p1"],
        ),
        FieldCandidate(
            candidate_id="c1",
            field="totalAmount",
            raw_text="合計 ¥1,540",
            normalized_value="1540",
            polygon_ids=["p2"],
        ),
        FieldCandidate(
            candidate_id="c_null",
            field="totalAmount",
            raw_text="",
            normalized_value=None,
            polygon_ids=[],
            is_null=True,
        ),
    ]

    annotations = {
        "fields": {
            "totalAmount": {
                "value": "1540",
                "polygon_ids": ["p2"],
            }
        }
    }

    annotations["polygons"] = [{"polygon_id": "p2", "box_1000": [700, 100, 800, 900]}]
    doc = OcrDocument("fixture", 1000, 1000, [
        OcrPolygon("p1", "小計 ¥1,000", (600, 100, 650, 900)),
        OcrPolygon("p2", "合計 ¥1,540", (700, 100, 800, 900)),
    ])
    result = align_labels(candidates, annotations, "totalAmount", ocr_document=doc)
    assert isinstance(result, CandidateLabelAlignmentResult)
    assert result.has_positive_match is True
    assert result.matched_candidate_id == "c1"
    # c1 has positive relevance, others 0
    relevances = {c.candidate_id: rel for c, rel in zip(candidates, result.relevance_scores)}
    assert relevances["c1"] > 0
    assert relevances["c0"] == 0
    assert relevances["c_null"] == 0


def test_align_labels_disambiguate_identical_values():
    """
    Subtotal and Total have identical monetary values (e.g. tax-free or zero-tax items).
    Ground truth polygon_id disambiguates which candidate is positive.
    """
    candidates = [
        FieldCandidate(
            candidate_id="c_subtotal",
            field="totalAmount",
            raw_text="小計 ¥1,000",
            normalized_value="1000",
            polygon_ids=["p_sub"],
        ),
        FieldCandidate(
            candidate_id="c_total",
            field="totalAmount",
            raw_text="合計 ¥1,000",
            normalized_value="1000",
            polygon_ids=["p_tot"],
        ),
        FieldCandidate(
            candidate_id="c_null",
            field="totalAmount",
            raw_text="",
            normalized_value=None,
            polygon_ids=[],
            is_null=True,
        ),
    ]

    annotations = {
        "fields": {
            "totalAmount": {
                "value": "1000",
                "polygon_ids": ["p_tot"],
            }
        }
    }

    annotations["polygons"] = [{"polygon_id": "p_tot", "box_1000": [700, 100, 800, 900]}]
    doc = OcrDocument("fixture", 1000, 1000, [
        OcrPolygon("p_sub", "小計 ¥1,000", (600, 100, 650, 900)),
        OcrPolygon("p_tot", "合計 ¥1,000", (700, 100, 800, 900)),
    ])
    result = align_labels(candidates, annotations, "totalAmount", ocr_document=doc)
    assert result.has_positive_match is True
    assert result.matched_candidate_id == "c_total"
    relevances = {c.candidate_id: rel for c, rel in zip(candidates, result.relevance_scores)}
    assert relevances["c_total"] > 0
    assert relevances["c_subtotal"] == 0


def test_align_labels_missing_gt_targets_null():
    """When GT field is absent/null, the NULL candidate must be assigned the positive label."""
    candidates = [
        FieldCandidate(
            candidate_id="c1",
            field="totalAmount",
            raw_text="¥1,500",
            normalized_value="1500",
            polygon_ids=["p1"],
        ),
        FieldCandidate(
            candidate_id="c_null",
            field="totalAmount",
            raw_text="",
            normalized_value=None,
            polygon_ids=[],
            is_null=True,
        ),
    ]

    # No totalAmount in annotations
    annotations = {
        "fields": {
            "merchantName": {"value": "ローソン", "polygon_ids": []}
        }
    }

    result = align_labels(candidates, annotations, "totalAmount")
    assert result.has_positive_match is False
    assert result.matched_candidate_id == "c_null"
    relevances = {c.candidate_id: rel for c, rel in zip(candidates, result.relevance_scores)}
    assert relevances["c_null"] == 1
    assert relevances["c1"] == 0


def test_align_labels_candidate_miss_targets_null_and_never_inserts_gt():
    """
    When OCR missed the ground truth field, NO candidate matches GT.
    The NULL candidate receives positive label, candidate miss is reported,
    and GT answer is NEVER artificially injected into the candidate list.
    """
    candidates = [
        FieldCandidate(
            candidate_id="c0",
            field="totalAmount",
            raw_text="お預り ¥5,000",
            normalized_value="5000",
            polygon_ids=["p0"],
        ),
        FieldCandidate(
            candidate_id="c_null",
            field="totalAmount",
            raw_text="",
            normalized_value=None,
            polygon_ids=[],
            is_null=True,
        ),
    ]

    annotations = {
        "fields": {
            "totalAmount": {
                "value": "2480",  # Value never appeared in OCR candidates
                "polygon_ids": ["p_unrecognized"],
            }
        }
    }

    result = align_labels(candidates, annotations, "totalAmount")
    # Must report candidate miss
    assert result.has_positive_match is False
    assert result.is_candidate_miss is True
    # NULL candidate must receive positive label (abstain)
    assert result.matched_candidate_id == "c_null"
    relevances = {c.candidate_id: rel for c, rel in zip(candidates, result.relevance_scores)}
    assert relevances["c_null"] == 1
    assert relevances["c0"] == 0

    # Invariant: GT value must not have been injected into candidates list
    assert len(candidates) == 2
    assert not any(c.normalized_value == "2480" for c in candidates)

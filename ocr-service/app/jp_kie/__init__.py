"""
Japanese Receipt Key Information Extraction (KIE) module.
Provides contracts, text/date/amount normalizers, candidate generators, and feature extractors.
"""

from app.jp_kie.contracts import FieldCandidate, OcrDocument, OcrPolygon
from app.jp_kie.normalize import (
    normalize_nfkc,
    parse_and_normalize_amount,
    parse_and_normalize_date,
    normalize_merchant_name,
)
from app.jp_kie.candidates import generate_candidates

__all__ = [
    "FieldCandidate",
    "OcrDocument",
    "OcrPolygon",
    "normalize_nfkc",
    "parse_and_normalize_amount",
    "parse_and_normalize_date",
    "normalize_merchant_name",
    "generate_candidates",
]

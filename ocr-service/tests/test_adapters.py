import pytest
from app.adapters.base import DocumentExtractionResult, BoundingBox

def test_document_extraction_result_normalization():
    box = BoundingBox(ymin=100, xmin=200, ymax=150, xmax=600)
    assert box.to_normalized_dict() == {"ymin": 100, "xmin": 200, "ymax": 150, "xmax": 600}

    result = DocumentExtractionResult(
        merchant_name="FamilyMart",
        transaction_date="2026-09-07",
        currency="JPY",
        total_amount="850.00",
        items=[],
        evidence=[],
        warnings=[]
    )
    assert result.total_amount == "850.00"

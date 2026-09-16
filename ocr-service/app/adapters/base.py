"""Base classes and data models for document understanding adapters."""

from abc import ABC, abstractmethod
from dataclasses import dataclass, field
from typing import Any, Dict, List, Optional


@dataclass
class BoundingBox:
    """Normalized bounding box in 0..1000 coordinate space [ymin, xmin, ymax, xmax]."""
    ymin: int
    xmin: int
    ymax: int
    xmax: int

    def to_normalized_dict(self) -> Dict[str, int]:
        return {
            "ymin": max(0, min(1000, int(self.ymin))),
            "xmin": max(0, min(1000, int(self.xmin))),
            "ymax": max(0, min(1000, int(self.ymax))),
            "xmax": max(0, min(1000, int(self.xmax))),
        }


@dataclass
class EvidenceItem:
    """Grounding evidence locating an extracted field on a source page."""
    field_path: str
    page_number: int
    bounding_box: BoundingBox
    extracted_text: Optional[str] = None
    confidence_score: Optional[float] = None

    def to_dict(self) -> Dict[str, Any]:
        return {
            "fieldPath": self.field_path,
            "pageNumber": self.page_number,
            "boundingBox": self.bounding_box.to_normalized_dict(),
            "extractedText": self.extracted_text,
            "confidenceScore": self.confidence_score,
        }


@dataclass
class ExtractedLineItem:
    """A single product or service line item parsed from the receipt."""
    ordinal: int
    label: str
    quantity: Optional[str] = None
    unit_price: Optional[str] = None
    amount: Optional[str] = None

    def to_dict(self) -> Dict[str, Any]:
        return {
            "ordinal": self.ordinal,
            "label": self.label,
            "quantity": self.quantity,
            "unitPrice": self.unit_price,
            "amount": self.amount,
        }


@dataclass
class DocumentExtractionResult:
    """Structured extraction output from an OCR or VLM adapter."""
    merchant_name: Optional[str] = None
    transaction_date: Optional[str] = None
    currency: Optional[str] = None
    total_amount: Optional[str] = None
    items: List[ExtractedLineItem] = field(default_factory=list)
    evidence: List[EvidenceItem] = field(default_factory=list)
    warnings: List[str] = field(default_factory=list)
    raw_text: Optional[str] = None
    engine: Optional[str] = None
    status: str = "SUCCEEDED"
    error_message: Optional[str] = None

    def to_dict(self) -> Dict[str, Any]:
        return {
            "merchantName": self.merchant_name,
            "transactionDate": self.transaction_date,
            "currency": self.currency,
            "totalAmount": self.total_amount,
            "items": [it.to_dict() for it in self.items],
            "evidence": [ev.to_dict() for ev in self.evidence],
            "warnings": self.warnings,
            "rawText": self.raw_text,
            "engine": self.engine,
            "status": self.status,
            "errorMessage": self.error_message,
        }


class BaseDocumentAdapter(ABC):
    """Abstract base class implemented by all OCR and VLM model adapters."""

    @property
    def is_available(self) -> bool:
        """Indicates whether the underlying inference engine or credentials are ready."""
        return True

    @abstractmethod
    def extract(self, image_bytes: bytes, **kwargs: Any) -> DocumentExtractionResult:
        """Process image binary and return structured document extraction result."""
        pass

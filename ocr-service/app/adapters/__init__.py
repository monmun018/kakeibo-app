"""Adapters for multi-engine OCR and Document Understanding."""
from .base import BaseDocumentAdapter, BoundingBox, DocumentExtractionResult, EvidenceItem, ExtractedLineItem

__all__ = [
    "BaseDocumentAdapter",
    "BoundingBox",
    "DocumentExtractionResult",
    "EvidenceItem",
    "ExtractedLineItem",
]

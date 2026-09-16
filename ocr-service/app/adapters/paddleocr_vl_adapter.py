"""PaddleOCR-VL-1.6 multimodal adapter for complex receipt and scan layout analysis."""

from typing import Any, Optional
from .base import BaseDocumentAdapter, DocumentExtractionResult


class PaddleOcrVlAdapter(BaseDocumentAdapter):
    """Multimodal document adapter handling complex multi-column and dense receipt layouts."""

    def __init__(self, model_path: Optional[str] = None):
        self._model_path = model_path

    @property
    def is_available(self) -> bool:
        """Check if multimodal model path is configured."""
        return self._model_path is not None

    def extract(self, image_bytes: bytes, **kwargs: Any) -> DocumentExtractionResult:
        """Extract structured entities from complex layout."""
        if not self._model_path:
            return DocumentExtractionResult(
                merchant_name=None,
                transaction_date=None,
                currency=None,
                total_amount=None,
                items=[],
                evidence=[],
                warnings=["PaddleOCR-VL engine is UNAVAILABLE: Model weights not configured."],
                engine="paddleocr_vl",
                status="UNAVAILABLE",
            )
        return DocumentExtractionResult(
            merchant_name=None,
            transaction_date=None,
            currency=None,
            total_amount=None,
            items=[],
            evidence=[],
            warnings=["PaddleOCR-VL engine is UNAVAILABLE: Multimodal inference pipeline not loaded in runtime."],
            engine="paddleocr_vl",
            status="UNAVAILABLE",
        )

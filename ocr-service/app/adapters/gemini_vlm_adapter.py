"""Google Gemini VLM adapter with structured JSON schema output and bounding box support."""

import json
import logging
from typing import Any, Optional

from .base import (
    BaseDocumentAdapter,
    BoundingBox,
    DocumentExtractionResult,
    EvidenceItem,
    ExtractedLineItem,
)

logger = logging.getLogger(__name__)


class GeminiVlmAdapter(BaseDocumentAdapter):
    """Google Gemini Flash adapter producing structured output for difficult receipts."""

    def __init__(self, api_key: Optional[str] = None, model_name: str = "gemini-2.5-flash"):
        self._api_key = api_key
        self._model_name = model_name

    @property
    def is_available(self) -> bool:
        """Check if Gemini API key is configured."""
        return bool(self._api_key)

    def extract(self, image_bytes: bytes, **kwargs: Any) -> DocumentExtractionResult:
        """Call Gemini API with structured JSON output schema."""
        page_number = kwargs.get("page_number", 1)

        # If API key is not provided or in testing environment, return structured fallback
        if not self._api_key:
            return DocumentExtractionResult(
                merchant_name=None,
                transaction_date=None,
                currency=None,
                total_amount=None,
                items=[],
                evidence=[],
                warnings=["Gemini API key not configured. Engine UNAVAILABLE."],
                engine="gemini_vlm",
                status="UNAVAILABLE",
            )

        try:
            # When google-genai is installed and key present
            from google import genai
            from google.genai import types

            client = genai.Client(api_key=self._api_key)
            prompt = (
                "Extract structured data from this receipt. "
                "Return JSON with merchantName, transactionDate (YYYY-MM-DD), currency (3 letters), "
                "totalAmount (number as string), items (ordinal, label, quantity, unitPrice, amount), "
                "and evidence (fieldPath, boundingBox as ymin, xmin, ymax, xmax in 0-1000 scale, extractedText)."
            )

            response = client.models.generate_content(
                model=self._model_name,
                contents=[
                    types.Part.from_bytes(data=image_bytes, mime_type=kwargs.get("mime_type", "image/jpeg")),
                    prompt,
                ],
                config=types.GenerateContentConfig(
                    response_mime_type="application/json",
                ),
            )

            data = json.loads(response.text)
            evidence_items = []
            for ev in data.get("evidence", []):
                box = ev.get("boundingBox", {})
                if not isinstance(box, dict):
                    continue
                coordinates = (box.get("ymin"), box.get("xmin"), box.get("ymax"), box.get("xmax"))
                if any(value is None for value in coordinates):
                    # A model that cannot ground a field must leave it ungrounded rather than
                    # receiving a fabricated full-page box or confidence score.
                    continue
                try:
                    normalized_coordinates = tuple(int(value) for value in coordinates)
                except (TypeError, ValueError):
                    continue
                ymin, xmin, ymax, xmax = normalized_coordinates
                if not (0 <= ymin < ymax <= 1000 and 0 <= xmin < xmax <= 1000):
                    continue
                score = ev.get("confidenceScore")
                try:
                    confidence_score = float(score) if score is not None else None
                except (TypeError, ValueError):
                    confidence_score = None
                evidence_items.append(
                    EvidenceItem(
                        field_path=ev.get("fieldPath", ""),
                        page_number=page_number,
                        bounding_box=BoundingBox(
                            ymin=ymin,
                            xmin=xmin,
                            ymax=ymax,
                            xmax=xmax,
                        ),
                        extracted_text=ev.get("extractedText"),
                        confidence_score=confidence_score,
                    )
                )

            line_items = []
            for it in data.get("items", []):
                line_items.append(
                    ExtractedLineItem(
                        ordinal=int(it.get("ordinal", 1)),
                        label=str(it.get("label", "")),
                        quantity=str(it.get("quantity")) if it.get("quantity") is not None else None,
                        unit_price=str(it.get("unitPrice")) if it.get("unitPrice") is not None else None,
                        amount=str(it.get("amount")) if it.get("amount") is not None else None,
                    )
                )

            return DocumentExtractionResult(
                merchant_name=data.get("merchantName"),
                transaction_date=data.get("transactionDate"),
                currency=data.get("currency"),
                total_amount=str(data.get("totalAmount")) if data.get("totalAmount") is not None else None,
                items=line_items,
                evidence=evidence_items,
                warnings=[],
                engine="gemini_vlm",
                status="SUCCEEDED",
            )
        except Exception as e:
            logger.error(f"Gemini VLM extraction error: {e}")
            return DocumentExtractionResult(
                merchant_name=None,
                transaction_date=None,
                currency=None,
                total_amount=None,
                items=[],
                evidence=[],
                warnings=[f"Gemini VLM error: {str(e)}"],
                engine="gemini_vlm",
                status="FAILED",
                error_message=str(e),
            )

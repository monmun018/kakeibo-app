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
                evidence_items.append(
                    EvidenceItem(
                        field_path=ev.get("fieldPath", ""),
                        page_number=page_number,
                        bounding_box=BoundingBox(
                            ymin=int(box.get("ymin", 0)),
                            xmin=int(box.get("xmin", 0)),
                            ymax=int(box.get("ymax", 1000)),
                            xmax=int(box.get("xmax", 1000)),
                        ),
                        extracted_text=ev.get("extractedText"),
                        confidence_score=0.95,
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

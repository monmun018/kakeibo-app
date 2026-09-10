"""Document processing pipeline for decode, rotation, engine dispatch, and schema validation."""

import base64
import io
import logging
import os
from typing import Any, Optional
from PIL import Image, ImageOps

from app.adapters.base import BaseDocumentAdapter, DocumentExtractionResult
from app.adapters.ppocr_adapter import PpocrAdapter
from app.adapters.paddleocr_vl_adapter import PaddleOcrVlAdapter
from app.adapters.gemini_vlm_adapter import GeminiVlmAdapter
from app.s3_payload import download_s3_payload
from app.schemas import ProcessRequest, ProcessResponse

logger = logging.getLogger(__name__)


class DocumentPipeline:
    """Orchestrates image normalization, engine selection, and output schema mapping."""

    def __init__(self, ocr_engine: Optional[Any] = None):
        self._ppocr = PpocrAdapter(paddle_ocr_engine=ocr_engine)
        self._paddle_vl = PaddleOcrVlAdapter()
        self._gemini = GeminiVlmAdapter(
            api_key=os.getenv("RECEIPT_OCR_GEMINI_API_KEY"),
            model_name=os.getenv("RECEIPT_OCR_MODEL_NAME", "gemini-2.5-flash"),
        )

    def select_adapter(self, engine_name: Optional[str]) -> BaseDocumentAdapter:
        name = (engine_name or "ppocr").lower()
        if name in {"paddleocr_vl", "vl"}:
            return self._paddle_vl
        if name in {"gemini", "gemini_vlm", "vlm"}:
            return self._gemini
        return self._ppocr

    def process(self, request: ProcessRequest) -> ProcessResponse:
        # Step 1: Decode input bytes
        if request.imageBase64:
            image_bytes = base64.b64decode(request.imageBase64)
        elif request.s3Uri or (request.bucket and request.key):
            image_bytes = download_s3_payload(request.s3Uri, request.bucket, request.key)
        else:
            image_bytes = b""

        # Step 2: Auto-orientation via EXIF
        if image_bytes:
            try:
                img = Image.open(io.BytesIO(image_bytes))
                img = ImageOps.exif_transpose(img)
                buffer = io.BytesIO()
                img.save(buffer, format="JPEG")
                image_bytes = buffer.getvalue()
            except Exception as e:
                logger.warning(f"Failed to normalize EXIF orientation: {e}")

        # Step 3: Dispatch to selected adapter
        adapter = self.select_adapter(request.engine)
        extraction: DocumentExtractionResult = adapter.extract(
            image_bytes,
            page_number=request.pageNumber,
            mime_type=request.mimeType or "image/jpeg",
        )

        # Step 4: Map extraction to validated response schema
        data = extraction.to_dict()
        return ProcessResponse(**data)

"""Document processing pipeline for decode, rotation, engine dispatch, and schema validation."""

import base64
import io
import logging
import os
from pathlib import Path
from typing import Any, Optional, Union
from PIL import Image, ImageOps

from app.adapters.base import BaseDocumentAdapter, DocumentExtractionResult
from app.adapters.ppocr_adapter import PpocrAdapter
from app.adapters.paddleocr_vl_adapter import PaddleOcrVlAdapter
from app.adapters.gemini_vlm_adapter import GeminiVlmAdapter
from app.jp_kie.artifact import JpKieArtifact
from app.jp_kie.extractor import JpReceiptExtractor
from app.s3_payload import download_s3_payload
from app.schemas import (
    ExtractionStatus,
    ProcessRequest,
    ProcessResponse,
    ProcessResponseV2,
    ProfileCapabilitiesV2,
)

logger = logging.getLogger(__name__)


class DocumentPipeline:
    """Orchestrates image normalization, engine selection, and output schema mapping."""

    def __init__(
        self,
        ocr_engine: Optional[Any] = None,
        artifact_dir: Optional[Union[Path, str]] = None,
        jp_extractor: Optional[JpReceiptExtractor] = None,
    ):
        self._ppocr = PpocrAdapter(paddle_ocr_engine=ocr_engine)
        self._paddle_vl = PaddleOcrVlAdapter()
        self._gemini = GeminiVlmAdapter(
            api_key=os.getenv("RECEIPT_OCR_GEMINI_API_KEY"),
            model_name=os.getenv("RECEIPT_OCR_MODEL_NAME", "gemini-2.5-flash"),
        )

        if jp_extractor is not None:
            self._jp_extractor = jp_extractor
            self._artifact_dir = getattr(jp_extractor, "artifact_dir", None)
        else:
            if artifact_dir is not None:
                self._artifact_dir = Path(artifact_dir)
            else:
                default_art = Path(__file__).resolve().parent.parent / "artifacts" / "jp-kie-v1"
                self._artifact_dir = Path(os.getenv("JP_KIE_ARTIFACT_DIR", default_art))

            self._jp_extractor = None
            self._init_jp_extractor()

    def _init_jp_extractor(self) -> None:
        """Initialize Japanese KIE extractor with locked artifact bundle."""
        try:
            if self._artifact_dir and self._artifact_dir.exists():
                self._jp_extractor = JpReceiptExtractor(artifact_dir=self._artifact_dir)
                logger.info("Initialized JpReceiptExtractor from %s", self._artifact_dir)
            else:
                self._jp_extractor = JpReceiptExtractor()
                logger.warning("Artifact dir %s not found; initialized unweighted JpReceiptExtractor", self._artifact_dir)
        except Exception as ex:
            logger.error("Failed to load JpReceiptExtractor: %s", ex)
            self._jp_extractor = None

    def select_adapter(self, engine_name: Optional[str]) -> BaseDocumentAdapter:
        name = (engine_name or "ppocr").lower()
        if name in {"paddleocr_vl", "vl"}:
            return self._paddle_vl
        if name in {"gemini", "gemini_vlm", "vlm"}:
            return self._gemini
        return self._ppocr

    def process(self, request: ProcessRequest) -> Union[ProcessResponseV2, ProcessResponse]:
        # Step 1: Check single-page constraint for JP profile
        if request.profile == "jp-receipt-v1" and request.pageNumber > 1:
            return ProcessResponseV2(
                schemaVersion="2.0",
                profile="jp-receipt-v1",
                extractionStatus=ExtractionStatus.FAILED,
                modelVersion=None,
                fields={},
                regions=[],
                warnings=["Multi-page documents are not supported for jp-receipt-v1 (maxPages=1)."],
                capabilities=ProfileCapabilitiesV2(allowsExternalAiFallback=False),
            )

        # Step 2: Decode input bytes
        if request.imageBase64:
            image_bytes = base64.b64decode(request.imageBase64)
        elif request.s3Uri or (request.bucket and request.key):
            image_bytes = download_s3_payload(request.s3Uri, request.bucket, request.key)
        else:
            image_bytes = b""

        # Step 3: Auto-orientation via EXIF
        if image_bytes:
            try:
                img = Image.open(io.BytesIO(image_bytes))
                img = ImageOps.exif_transpose(img)
                buffer = io.BytesIO()
                img.save(buffer, format="JPEG")
                image_bytes = buffer.getvalue()
            except Exception as e:
                logger.warning(f"Failed to normalize EXIF orientation: {e}")

        # Step 4: Dispatch to JP extractor if profile is jp-receipt-v1
        if request.profile == "jp-receipt-v1":
            return self._process_jp(image_bytes, request)

        # Step 5: Legacy dispatch (Schema v1)
        adapter = self.select_adapter(request.engine)
        extraction: DocumentExtractionResult = adapter.extract(
            image_bytes,
            page_number=request.pageNumber,
            mime_type=request.mimeType or "image/jpeg",
        )

        data = extraction.to_dict()
        return ProcessResponse(**data)

    def _process_jp(self, image_bytes: bytes, request: ProcessRequest) -> ProcessResponseV2:
        """
        Process Japanese receipt via local PP-OCR and CatBoost KIE rankers.
        Strict invariant: External AI fallback (Gemini/VLM) is FORBIDDEN.
        """
        # 1. Model readiness check: model missing or corrupted must fail explicitly
        if self._jp_extractor is None or not self._jp_extractor.is_ready:
            return ProcessResponseV2(
                schemaVersion="2.0",
                profile="jp-receipt-v1",
                extractionStatus=ExtractionStatus.FAILED,
                modelVersion=None,
                fields={},
                regions=[],
                warnings=["JP KIE model weights not loaded, missing, or corrupted."],
                capabilities=ProfileCapabilitiesV2(allowsExternalAiFallback=False),
            )

        # 2. Run local PP-OCR detection and recognition
        ocr_doc, ocr_warnings = self._ppocr.extract_ocr_document(image_bytes, image_id="receipt")

        if ocr_doc is None:
            return ProcessResponseV2(
                schemaVersion="2.0",
                profile="jp-receipt-v1",
                extractionStatus=ExtractionStatus.FAILED,
                modelVersion=None,
                fields={},
                regions=[],
                warnings=["OCR engine failed to process image: " + "; ".join(ocr_warnings)],
                capabilities=ProfileCapabilitiesV2(allowsExternalAiFallback=False),
            )

        # 3. Extract structured Schema v2 output via JpReceiptExtractor
        raw_result = self._jp_extractor.extract(ocr_doc)
        if ocr_warnings:
            raw_result.setdefault("warnings", []).extend(ocr_warnings)

        return ProcessResponseV2.model_validate(raw_result)


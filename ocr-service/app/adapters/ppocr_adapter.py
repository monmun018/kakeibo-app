"""PP-OCRv6 adapter with coordinate normalization and receipt parsing heuristics."""

import io
import re
from typing import Any, List, Optional, Tuple
from PIL import Image

from app.evidence_helpers import (
    EvidenceLineInput,
    extract_valid_iso_date,
    is_merchant_noise_line,
    is_non_purchase_date_line,
    rank_date_candidates,
    rank_merchant_candidates,
)
from .base import (
    BaseDocumentAdapter,
    BoundingBox,
    DocumentExtractionResult,
    EvidenceItem,
    ExtractedLineItem,
)


class PpocrAdapter(BaseDocumentAdapter):
    """PaddlePaddle PP-OCRv6 adapter parsing receipts into structured contracts."""

    def __init__(self, paddle_ocr_engine: Optional[Any] = None):
        self._engine = paddle_ocr_engine

    @property
    def is_available(self) -> bool:
        """Check if underlying PaddleOCR engine is configured and ready."""
        return self._engine is not None

    def extract_ocr_document(
        self,
        image_bytes: bytes,
        image_id: str = "receipt",
    ) -> Tuple[Optional[Any], List[str]]:
        """
        Run OCR detection and recognition, normalizing detected bounding boxes to [0, 1000]
        and returning an OcrDocument ready for KIE feature extraction and candidate generation.
        """
        warnings: List[str] = []
        if self._engine is None:
            return None, ["PP-OCR engine not loaded or unavailable."]

        try:
            image = Image.open(io.BytesIO(image_bytes))
            width, height = image.size
        except Exception:
            width, height = 1000, 1000
            image = None

        try:
            import numpy as np
            image_input = np.array(image.convert("RGB")) if image is not None else image_bytes
            ocr_results = self._engine.ocr(image_input)

            from app.ocr_normalization import cluster_lines_with_details, normalize_prediction_entries
            from app.jp_kie.contracts import OcrDocument, OcrPolygon

            polygons: List[OcrPolygon] = []
            text_lines: List[str] = []
            entries = normalize_prediction_entries(ocr_results, default_page=1)
            if entries:
                text_lines, _, line_details = cluster_lines_with_details(entries)
                for idx, detail in enumerate(line_details):
                    # Clustering may invent coordinates for ordering text-only OCR.
                    # Those coordinates are never detector evidence or KIE features.
                    if not detail.get("has_source_box") or detail.get("source_box") is None:
                        warnings.append("OCR_GEOMETRY_MISSING: text retained without field evidence.")
                        continue
                    b = detail["source_box"]
                    ymin_1000 = int(max(0, min(1000, round((b[0] / height) * 1000)))) if height > 0 else 0
                    xmin_1000 = int(max(0, min(1000, round((b[1] / width) * 1000)))) if width > 0 else 0
                    ymax_1000 = int(max(0, min(1000, round((b[2] / height) * 1000)))) if height > 0 else 1000
                    xmax_1000 = int(max(0, min(1000, round((b[3] / width) * 1000)))) if width > 0 else 1000
                    score = detail.get("score")
                    if any(box.get("score") is None for box in detail["constituent_boxes"]):
                        score = None
                    polygons.append(
                        OcrPolygon(
                            polygon_id=f"p{idx+1}",
                            text=str(detail["text"]),
                            box_1000=(ymin_1000, xmin_1000, ymax_1000, xmax_1000),
                            confidence=float(score) if score is not None else None,
                            line_index=len(polygons),
                        )
                    )
            elif ocr_results and isinstance(ocr_results, list) and ocr_results and isinstance(ocr_results[0], list):
                for idx, line in enumerate(ocr_results[0]):
                    box_coords = line[0]
                    text, score = str(line[1][0]), float(line[1][1])
                    xs = [pt[0] for pt in box_coords]
                    ys = [pt[1] for pt in box_coords]
                    ymin_1000 = int(max(0, min(1000, round((min(ys) / height) * 1000)))) if height > 0 else 0
                    xmin_1000 = int(max(0, min(1000, round((min(xs) / width) * 1000)))) if width > 0 else 0
                    ymax_1000 = int(max(0, min(1000, round((max(ys) / height) * 1000)))) if height > 0 else 1000
                    xmax_1000 = int(max(0, min(1000, round((max(xs) / width) * 1000)))) if width > 0 else 1000
                    polygons.append(
                        OcrPolygon(
                            polygon_id=f"p{idx+1}",
                            text=text,
                            box_1000=(ymin_1000, xmin_1000, ymax_1000, xmax_1000),
                            confidence=score,
                            line_index=len(polygons),
                        )
                    )

            raw_text = "\n".join(text_lines or [p.text for p in polygons if p.text])
            doc = OcrDocument(
                image_id=image_id,
                width=width,
                height=height,
                polygons=polygons,
                raw_text=raw_text,
            )
            return doc, warnings
        except Exception as e:
            return None, [f"OCR engine extraction failed: {e}"]


    def extract(self, image_bytes: bytes, **kwargs: Any) -> DocumentExtractionResult:
        """Extract structured fields using OCR detection boxes and rule-based heuristics."""
        page_number = kwargs.get("page_number", 1)
        warnings: List[str] = []

        # Step 1: Open image and read dimensions for coordinate normalization
        image = None
        try:
            image = Image.open(io.BytesIO(image_bytes))
            width, height = image.size
        except Exception:
            width, height = 1000, 1000

        # Step 2: Extract text lines and bounding boxes (real OCR or fallback)
        raw_lines: List[Tuple[str, List[int], Optional[List[int]], Optional[float]]] = []
        status = "SUCCEEDED"
        error_message: Optional[str] = None
        if self._engine is None:
            status = "UNAVAILABLE"
            warnings.append("PP-OCR engine not loaded. Engine UNAVAILABLE. Evidence will be empty.")
        else:
            try:
                import numpy as np
                image_input = np.array(image.convert("RGB")) if image is not None else image_bytes
                ocr_results = self._engine.ocr(image_input)
                from app.ocr_normalization import cluster_lines_with_details, normalize_prediction_entries
                entries = normalize_prediction_entries(ocr_results, default_page=page_number)
                if entries:
                    _, _, line_details = cluster_lines_with_details(entries)
                    for detail in line_details:
                        b = detail["box"]
                        score = detail.get("score")
                        raw_lines.append((
                            detail["text"],
                            [int(b[0]), int(b[1]), int(b[2]), int(b[3])],
                            ([int(v) for v in detail["source_box"]]
                             if detail.get("has_source_box") and detail.get("source_box")
                             else None),
                            float(score) if score is not None else None,
                        ))
                elif ocr_results and isinstance(ocr_results, list) and ocr_results and isinstance(ocr_results[0], list):
                    for line in ocr_results[0]:
                        box_coords = line[0]
                        text, score = line[1][0], float(line[1][1])
                        xs = [pt[0] for pt in box_coords]
                        ys = [pt[1] for pt in box_coords]
                        box = [int(min(ys)), int(min(xs)), int(max(ys)), int(max(xs))]
                        raw_lines.append((text, box, box, score))
            except Exception as e:
                status = "FAILED"
                error_message = str(e)
                warnings.append(f"OCR engine error: {e}")

        if not raw_lines and self._engine is not None and status != "FAILED":
            warnings.append("OCR detected no text lines in this image.")

        # Step 3: Heuristic field extraction from detected lines
        merchant_name: Optional[str] = None
        transaction_date: Optional[str] = None
        currency: Optional[str] = None
        total_amount: Optional[str] = None
        evidence: List[EvidenceItem] = []
        items: List[ExtractedLineItem] = []

        amount_pattern = re.compile(
            r"(?<!\d)(?:[¥$₫￥]\s*)?((?:\d{1,3}(?:[,\s]\d{3})+|\d+)(?:\.\d{1,2})?)(?!\d)"
        )
        evidence_entries: List[EvidenceLineInput] = []

        for idx, (text, box, source_box, score) in enumerate(raw_lines):
            norm_box = BoundingBox(
                ymin=int((box[0] / height) * 1000) if height > 0 else 0,
                xmin=int((box[1] / width) * 1000) if width > 0 else 0,
                ymax=int((box[2] / height) * 1000) if height > 0 else 1000,
                xmax=int((box[3] / width) * 1000) if width > 0 else 1000,
            )
            if source_box is not None:
                evidence_entries.append(
                    EvidenceLineInput(
                        text=text.strip(),
                        box_1000=(norm_box.ymin, norm_box.xmin, norm_box.ymax, norm_box.xmax),
                        score=score,
                        page_number=page_number,
                        line_index=idx,
                    )
                )
            else:
                # Text-only fallbacks never create highlights. Ranked detector results take priority.
                if merchant_name is None and idx < 12 and not is_merchant_noise_line(text):
                    merchant_name = text.strip()
                if transaction_date is None and not is_non_purchase_date_line(text):
                    transaction_date = extract_valid_iso_date(text)

            # Currency check
            if "¥" in text or "￥" in text or "円" in text or "JPY" in text:
                currency = "JPY"
            elif "₫" in text or "VND" in text:
                currency = "VND"
            elif "$" in text or "USD" in text:
                currency = "USD"

            # Total amount check (prioritize 合計 over 小計)
            if any(k in text for k in ["合計", "Total", "TOTAL", "Tổng", "AMOUNT"]):
                amt_match = amount_pattern.search(text)
                if amt_match:
                    clean_amt = amt_match.group(1).replace(",", "").replace(" ", "")
                    total_amount = clean_amt
                    if source_box is not None:
                        evidence.append(
                            EvidenceItem(
                                field_path="totalAmount",
                                page_number=page_number,
                                bounding_box=norm_box,
                                extracted_text=text,
                                confidence_score=score,
                            )
                        )
            elif not total_amount and "小計" in text:
                amt_match = amount_pattern.search(text)
                if amt_match:
                    total_amount = amt_match.group(1).replace(",", "").replace(" ", "")

        ranked_merchants = rank_merchant_candidates(evidence_entries, max_candidates=5)
        if ranked_merchants:
            merchant_name = ranked_merchants[0].text
            for entry in ranked_merchants:
                evidence.append(
                    EvidenceItem(
                        field_path="merchantName",
                        page_number=entry.page_number,
                        bounding_box=BoundingBox(
                            ymin=entry.box_1000[0],
                            xmin=entry.box_1000[1],
                            ymax=entry.box_1000[2],
                            xmax=entry.box_1000[3],
                        ),
                        extracted_text=entry.text,
                        confidence_score=entry.score,
                    )
                )

        ranked_dates = rank_date_candidates(evidence_entries, max_candidates=3)
        if ranked_dates:
            transaction_date = ranked_dates[0][0]
            for _, entry in ranked_dates:
                evidence.append(
                    EvidenceItem(
                        field_path="transactionDate",
                        page_number=entry.page_number,
                        bounding_box=BoundingBox(
                            ymin=entry.box_1000[0],
                            xmin=entry.box_1000[1],
                            ymax=entry.box_1000[2],
                            xmax=entry.box_1000[3],
                        ),
                        extracted_text=entry.text,
                        confidence_score=entry.score,
                    )
                )

        if not total_amount:
            warnings.append("Không thể tự động xác định tổng tiền thanh toán.")
        if not transaction_date:
            warnings.append("Chưa tìm thấy ngày giao dịch trên hóa đơn.")

        raw_text_combined = "\n".join(l[0] for l in raw_lines)

        return DocumentExtractionResult(
            merchant_name=merchant_name,
            transaction_date=transaction_date,
            currency=currency,
            total_amount=total_amount,
            items=items,
            evidence=evidence,
            warnings=warnings,
            raw_text=raw_text_combined,
            engine="ppocr",
            status=status,
            error_message=error_message,
        )


# Backward-compatible alias
PpOcrAdapter = PpocrAdapter

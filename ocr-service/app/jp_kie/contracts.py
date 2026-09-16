"""
Data contracts for Japanese Key Information Extraction (KIE).

Defines standardized containers for OCR inputs, polygon geometry,
and candidate extractions.
"""

from __future__ import annotations

import dataclasses
from typing import Any, Dict, List, Optional, Sequence, Tuple


def transform_box_1000(
    points: Sequence[Sequence[float]],
    width: int,
    height: int,
    exif_orientation: int = 1,
) -> Tuple[Tuple[int, int, int, int], int, int]:
    """
    Transform raw pixel polygon points into normalized [0, 1000] box_1000 coordinates,
    accounting for EXIF orientation transpositions and rotations.

    Args:
        points: List of [x, y] coordinates in original pixel space.
        width: Original image pixel width.
        height: Original image pixel height.
        exif_orientation: Standard EXIF orientation (1=Normal, 3=180 deg, 6=90 deg CW, 8=270 deg CW).

    Returns:
        ((ymin, xmin, ymax, xmax), transformed_width, transformed_height)
    """
    w = max(width, 1)
    h = max(height, 1)

    transformed_points: List[Tuple[float, float]] = []
    final_w, final_h = w, h

    for pt in points:
        if not isinstance(pt, (list, tuple)) or len(pt) < 2:
            continue
        x, y = float(pt[0]), float(pt[1])

        if exif_orientation == 3:
            # 180 degrees
            tx, ty = w - x, h - y
            final_w, final_h = w, h
        elif exif_orientation == 6:
            # 90 degrees CW: (x, y) -> (H - y, x), dimensions swapped
            tx, ty = h - y, x
            final_w, final_h = h, w
        elif exif_orientation == 8:
            # 270 degrees CW: (x, y) -> (y, W - x), dimensions swapped
            tx, ty = y, w - x
            final_w, final_h = h, w
        else:
            # Normal (orientation 1 or unrecognized)
            tx, ty = x, y
            final_w, final_h = w, h

        transformed_points.append((tx, ty))

    if not transformed_points:
        return (0, 0, 1000, 1000), final_w, final_h

    xs = [p[0] for p in transformed_points]
    ys = [p[1] for p in transformed_points]

    ymin = max(0, min(1000, int((min(ys) / final_h) * 1000)))
    xmin = max(0, min(1000, int((min(xs) / final_w) * 1000)))
    ymax = max(0, min(1000, int((max(ys) / final_h) * 1000)))
    xmax = max(0, min(1000, int((max(xs) / final_w) * 1000)))

    return (ymin, xmin, ymax, xmax), final_w, final_h


@dataclasses.dataclass
class OcrPolygon:
    """
    A single OCR text detection line or polygon with geometry and confidence.

    Attributes:
        polygon_id: Unique string identifier for the polygon (e.g. 'p1', 'poly_0').
        text: Raw extracted text string.
        box_1000: Bounding box in [0, 1000] coordinate space as (ymin, xmin, ymax, xmax).
        confidence: OCR confidence score in [0.0, 1.0], or None if missing.
        raw_polygon: Original pixel polygon coordinates [[x1, y1], [x2, y2], ...].
        line_index: Vertical reading order line index (0-indexed).
    """
    polygon_id: str
    text: str
    box_1000: Tuple[int, int, int, int]
    confidence: Optional[float] = None
    raw_polygon: Optional[List[List[float]]] = None
    line_index: int = 0

    def to_dict(self) -> Dict[str, Any]:
        return {
            "polygon_id": self.polygon_id,
            "text": self.text,
            "box_1000": list(self.box_1000),
            "confidence": self.confidence,
            "raw_polygon": self.raw_polygon,
            "line_index": self.line_index,
        }


@dataclasses.dataclass
class OcrDocument:
    """
    Normalized document representation containing all OCR text detections for a receipt.

    Attributes:
        image_id: Unique document or image identifier.
        width: Image width in pixels.
        height: Image height in pixels.
        polygons: List of detected text polygons.
        raw_text: Full concatenated text content.
    """
    image_id: str
    width: int
    height: int
    polygons: List[OcrPolygon] = dataclasses.field(default_factory=list)
    raw_text: str = ""

    @classmethod
    def from_ocr_output(
        cls,
        image_id: str,
        polygons: List[Dict[str, Any]],
        image_width: int = 1000,
        image_height: int = 1000,
        raw_text: Optional[str] = None,
        exif_orientation: int = 1,
    ) -> OcrDocument:
        """Create OcrDocument from raw OCR engine output dictionaries with EXIF handling."""
        parsed_polys: List[OcrPolygon] = []
        full_text_lines: List[str] = []

        w = max(image_width, 1)
        h = max(image_height, 1)
        effective_w, effective_h = w, h

        for idx, p in enumerate(polygons):
            poly_id = str(p.get("polygon_id") or p.get("id") or f"p{idx}")
            text = str(p.get("text") or "")
            conf = p.get("confidence")
            if conf is not None:
                try:
                    conf = float(conf)
                except (ValueError, TypeError):
                    conf = None

            # Determine box_1000 with EXIF transform if pixel points provided
            box_1000: Tuple[int, int, int, int]
            if "polygon" in p and isinstance(p["polygon"], (list, tuple)) and len(p["polygon"]) >= 4:
                box_1000, effective_w, effective_h = transform_box_1000(
                    p["polygon"], w, h, exif_orientation=exif_orientation
                )
            elif "box_1000" in p and isinstance(p["box_1000"], (list, tuple)) and len(p["box_1000"]) == 4:
                b = p["box_1000"]
                box_1000 = (int(b[0]), int(b[1]), int(b[2]), int(b[3]))
            elif "box" in p and isinstance(p["box"], dict):
                b = p["box"]
                box_1000 = (
                    int(b.get("ymin", 0)),
                    int(b.get("xmin", 0)),
                    int(b.get("ymax", 1000)),
                    int(b.get("xmax", 1000)),
                )
            else:
                box_1000 = (0, 0, 1000, 1000)

            parsed_polys.append(
                OcrPolygon(
                    polygon_id=poly_id,
                    text=text,
                    box_1000=box_1000,
                    confidence=conf,
                    raw_polygon=p.get("polygon"),
                    line_index=idx,
                )
            )
            full_text_lines.append(text)

        doc_text = raw_text if raw_text is not None else "\n".join(full_text_lines)
        return cls(
            image_id=str(image_id),
            width=effective_w,
            height=effective_h,
            polygons=parsed_polys,
            raw_text=doc_text,
        )

    @classmethod
    def from_unlabeled_input(cls, data: Dict[str, Any]) -> OcrDocument:
        """Create OcrDocument from to_unlabeled_ocr_input record format."""
        meta = data.get("image_metadata", {})
        width = int(meta.get("width") or 1000)
        height = int(meta.get("height") or 1000)
        exif_orientation = int(meta.get("exif_orientation") or 1)
        return cls.from_ocr_output(
            image_id=data.get("image_id", "unknown"),
            polygons=data.get("polygons", []),
            image_width=width,
            image_height=height,
            raw_text=data.get("raw_text"),
            exif_orientation=exif_orientation,
        )


@dataclasses.dataclass
class FieldCandidate:
    """
    Extracted candidate token/span for a target receipt field.

    Attributes:
        candidate_id: Unique candidate identifier (e.g. 'c0', 'cand_null').
        field: Name of the target field ('merchantName', 'transactionDate', 'totalAmount').
        raw_text: Raw OCR text snippet producing this candidate.
        normalized_value: Standardized value (e.g. '1343' for amount, '2023-10-15' for date).
        polygon_ids: List of polygon IDs providing evidence for this candidate.
        bounding_box: Bounding box in [0, 1000] coordinate space (ymin, xmin, ymax, xmax).
        confidence: Upstream OCR confidence or initial score.
        is_null: True if this candidate represents the explicit NULL/abstain choice.
        context_text: Surrounding text or adjacent line labels.
        metadata: Domain-specific extraction metadata (flags, match groups, etc.).
    """
    candidate_id: str
    field: str
    raw_text: str
    normalized_value: Optional[str]
    polygon_ids: List[str] = dataclasses.field(default_factory=list)
    bounding_box: Optional[Tuple[int, int, int, int]] = None
    confidence: Optional[float] = None
    is_null: bool = False
    context_text: str = ""
    metadata: Dict[str, Any] = dataclasses.field(default_factory=dict)

    def to_dict(self) -> Dict[str, Any]:
        return {
            "candidate_id": self.candidate_id,
            "field": self.field,
            "raw_text": self.raw_text,
            "normalized_value": self.normalized_value,
            "polygon_ids": self.polygon_ids,
            "bounding_box": list(self.bounding_box) if self.bounding_box else None,
            "confidence": self.confidence,
            "is_null": self.is_null,
            "context_text": self.context_text,
            "metadata": self.metadata,
        }

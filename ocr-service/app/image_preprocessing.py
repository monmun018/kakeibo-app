"""Shared image normalization for online extraction and offline OCR caches."""

import io

from PIL import Image, ImageOps

PREPROCESSING_VERSION = "jp-document-v1-exif-rgb-jpeg"


def normalize_document_image(image_bytes: bytes) -> bytes:
    """Apply EXIF orientation and encode RGB pixels consistently for OCR.

    Invalid images raise rather than producing a cache entry with guessed geometry.
    Callers must pin PREPROCESSING_VERSION with the OCR model identity.
    """
    with Image.open(io.BytesIO(image_bytes)) as image:
        oriented = ImageOps.exif_transpose(image).convert("RGB")
        output = io.BytesIO()
        oriented.save(output, format="JPEG")
        return output.getvalue()

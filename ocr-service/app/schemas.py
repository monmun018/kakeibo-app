"""Pydantic schemas for the stateless document processing API."""

from typing import Any, List, Optional
from pydantic import BaseModel, Field, model_validator


class BoundingBoxSchema(BaseModel):
    ymin: int = Field(..., ge=0, le=1000)
    xmin: int = Field(..., ge=0, le=1000)
    ymax: int = Field(..., ge=0, le=1000)
    xmax: int = Field(..., ge=0, le=1000)


class EvidenceItemSchema(BaseModel):
    fieldPath: str
    pageNumber: int = 1
    boundingBox: BoundingBoxSchema
    extractedText: Optional[str] = None
    confidenceScore: Optional[float] = None


class ExtractedLineItemSchema(BaseModel):
    ordinal: int
    label: str
    quantity: Optional[str] = None
    unitPrice: Optional[str] = None
    amount: Optional[str] = None


class ProcessRequest(BaseModel):
    imageBase64: Optional[str] = Field(None, min_length=1)
    s3Uri: Optional[str] = Field(None, min_length=1)
    bucket: Optional[str] = Field(None, min_length=1)
    key: Optional[str] = Field(None, min_length=1)
    mimeType: Optional[str] = "image/jpeg"
    pageNumber: int = 1
    engine: Optional[str] = "ppocr"

    @model_validator(mode="after")
    def check_input_present(self) -> "ProcessRequest":
        has_base64 = bool(self.imageBase64)
        has_s3_uri = bool(self.s3Uri)
        has_bucket_key = bool(self.bucket and self.key)
        if not (has_base64 or has_s3_uri or has_bucket_key):
            raise ValueError("Must provide imageBase64, s3Uri, or bucket and key.")
        return self


class ProcessResponse(BaseModel):
    schemaVersion: str = "1.0"
    merchantName: Optional[str] = None
    transactionDate: Optional[str] = None
    currency: Optional[str] = None
    totalAmount: Optional[str] = None
    items: List[ExtractedLineItemSchema] = Field(default_factory=list)
    evidence: List[EvidenceItemSchema] = Field(default_factory=list)
    warnings: List[str] = Field(default_factory=list)
    rawText: Optional[str] = None
    engine: Optional[str] = None
